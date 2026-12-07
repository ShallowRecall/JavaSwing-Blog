package com.zyproject.mail;

import com.icegreen.greenmail.util.GreenMail;
import com.icegreen.greenmail.util.ServerSetup;
import com.zyproject.config.MailConfig;
import jakarta.mail.MessagingException;
import jakarta.mail.SendFailedException;
import jakarta.mail.internet.InternetAddress;
import jakarta.mail.internet.MimeMessage;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLHandshakeException;
import javax.net.ssl.TrustManagerFactory;
import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.io.PrintStream;
import java.net.ConnectException;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyStore;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CopyOnWriteArrayList;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * What the site needs from the way it hands its letters to a mail server. GreenMail stands in for the server: on
 * 18145 it speaks plain SMTP and STARTTLS, and on 18146 TLS from the first byte.
 */
class SmtpMailSenderTest {
    private static final String LOOPBACK = "127.0.0.1";
    /** The name the certificate of these tests is made out to, which reaches the same server. */
    private static final String NAMED = "localhost";
    private static final int SMTP_PORT = 18145;
    private static final int SMTPS_PORT = 18146;
    private static final int SCRIPTED_PORT = 18147;
    private static final int CLOSED_PORT = 18148;
    private static final String SENDER = "blog@example.org";
    private static final String READER = "reader@example.org";
    private static final String USER = "mailer";
    private static final String PASSWORD = "the-letter-secret";
    private static final String SUBJECT = "确认你在「博客」的邮箱";
    private static final String TEXT = "打开下面的链接，账号就能用了：\nhttps://blog.example.org/verify?token=abc\n";
    private static final char[] KEYSTORE_PASSWORD = "changeit".toCharArray();

    private static Path certificateDirectory;
    private static Path certificate;

    private GreenMail server;
    /** What this JVM trusted before a test made it trust the certificate of its server. */
    private SSLContext trustBefore;

    /**
     * Makes the certificate of the servers that speak TLS with the keytool of this Java. Without one, the tests
     * of TLS are skipped, and say so.
     */
    @BeforeAll
    static void makeTheCertificateOfTheServers() throws Exception {
        Path keytool = Path.of(System.getProperty("java.home"), "bin", System.getProperty("os.name", "")
                .toLowerCase(Locale.ROOT).contains("win") ? "keytool.exe" : "keytool");
        if (!Files.isExecutable(keytool)) {
            return;
        }
        certificateDirectory = Files.createTempDirectory("blog-mail-test-");
        certificate = certificateDirectory.resolve("server.p12");
        int made = new ProcessBuilder(keytool.toString(), "-genkeypair", "-alias", "server", "-keyalg", "RSA",
                "-keysize", "2048", "-validity", "2", "-dname", "CN=" + NAMED + ", O=A mail server for a test",
                "-ext", "SAN=dns:" + NAMED, "-storetype", "PKCS12", "-keystore", certificate.toString(),
                "-storepass", new String(KEYSTORE_PASSWORD)).redirectErrorStream(true).start().waitFor();
        assertEquals(0, made, "keytool could not make the certificate of the servers of this test");
        // GreenMail reads these once, the first time one of its servers is started.
        System.setProperty("greenmail.tls.keystore.file", certificate.toString());
        System.setProperty("greenmail.tls.keystore.password", new String(KEYSTORE_PASSWORD));
    }

    @AfterAll
    static void removeTheCertificateOfTheServers() throws IOException {
        System.clearProperty("greenmail.tls.keystore.file");
        System.clearProperty("greenmail.tls.keystore.password");
        if (certificateDirectory != null) {
            Files.deleteIfExists(certificateDirectory.resolve("server.p12"));
            Files.deleteIfExists(certificateDirectory);
        }
    }

    @AfterEach
    void stopTheServerAndTrustWhatWasTrustedBefore() {
        if (trustBefore != null) {
            SSLContext.setDefault(trustBefore);
            trustBefore = null;
        }
        if (server != null) {
            server.stop();
            server = null;
        }
    }

    @Test
    void aLetterArrivesWithItsAddressItsSubjectAndItsText() throws Exception {
        start(plain());

        sender(LOOPBACK, SMTP_PORT, "", "", MailConfig.Security.NONE).send(READER, SUBJECT, TEXT);

        assertArrivedAsWritten(theLetter());
    }

    @Test
    void aFailedLetterLeavesTheSenderGoodForTheNextOnes() throws Exception {
        SmtpMailSender sender = sender(MailConfig.Security.NONE);
        assertTrue(failure(() -> sender.send(READER, SUBJECT, TEXT)).stream()
                .anyMatch(cause -> cause instanceof ConnectException));
        start(plain());

        sender.send(READER, SUBJECT, TEXT);
        sender.send(READER, SUBJECT, TEXT);

        assertTrue(server.waitForIncomingEmail(5_000, 2));
        assertEquals(2, server.getReceivedMessages().length);
    }

    @Test
    void aServerThatTakesAnybodyIsAskedForNeitherANameNorAPassword() throws Exception {
        try (ScriptedServer taking = new ScriptedServer(SCRIPTED_PORT, null, null)) {
            sender(LOOPBACK, SCRIPTED_PORT, "", "", MailConfig.Security.NONE).send(READER, SUBJECT, TEXT);

            assertEquals(List.of("EHLO", "MAIL", "RCPT", "DATA", "QUIT"), wordsOf(taking.commands));
        }
    }

    @Test
    void aServerThatWantsANameAndPasswordIsGivenThem() throws Exception {
        start(plain());
        server.setUser(USER, PASSWORD);

        sender(LOOPBACK, SMTP_PORT, USER, PASSWORD, MailConfig.Security.NONE).send(READER, SUBJECT, TEXT);

        assertArrivedAsWritten(theLetter());
    }

    @Test
    void aServerThatWantsANameAndPasswordRefusesASenderThatHasNone() throws Exception {
        // GreenMail takes every sender, so a server that needs a name and a password is written for this.
        try (ScriptedServer needing = new ScriptedServer(SCRIPTED_PORT, "MAIL", "530 5.7.0 Authentication required")) {
            List<Throwable> failure = failure(() -> sender(LOOPBACK, SCRIPTED_PORT, "", "", MailConfig.Security.NONE)
                    .send(READER, SUBJECT, TEXT));

            assertTrue(failure.stream().anyMatch(cause -> cause instanceof SendFailedException),
                    failure.toString());
            // Nothing was offered as a name and a password, and the letter was never asked for.
            assertEquals(List.of("EHLO", "MAIL", "RSET", "QUIT"), wordsOf(needing.commands));
        }
    }

    @Test
    void aWrongPasswordEndsInMailExceptionAndDeliversNothing() throws Exception {
        start(plain());
        server.setUser(USER, "what-the-server-expects");

        failure(() -> sender(LOOPBACK, SMTP_PORT, USER, PASSWORD, MailConfig.Security.NONE)
                .send(READER, SUBJECT, TEXT));

        assertNothingArrived();
    }

    @Test
    void startTlsIsRefusedByAServerThatDoesNotOfferIt() throws Exception {
        ServerSetup plainOnly = plain();
        plainOnly.setStartTlsEnabled(false);
        start(plainOnly);

        List<Throwable> failure = failure(() -> sender(MailConfig.Security.STARTTLS).send(READER, SUBJECT, TEXT));

        assertTrue(failure.stream().anyMatch(cause -> cause instanceof MessagingException
                && cause.getMessage().contains("STARTTLS")), failure.toString());
        assertNothingArrived();
    }

    @ParameterizedTest
    @EnumSource(value = MailConfig.Security.class, names = {"STARTTLS", "SSL"})
    void theLetterTravelsUnderTlsToAServerThatIsTrustedForItsName(MailConfig.Security security) throws Exception {
        assumeTheCertificateHasBeenMade();
        start(speaking(security));
        trustTheTestServer();

        sender(NAMED, portOf(security), "", "", security).send(READER, SUBJECT, TEXT);

        assertArrivedAsWritten(theLetter());
    }

    @ParameterizedTest
    @EnumSource(value = MailConfig.Security.class, names = {"STARTTLS", "SSL"})
    void aServerIsRefusedWhileNobodyVouchesForItsCertificate(MailConfig.Security security) throws Exception {
        assumeTheCertificateHasBeenMade();
        start(speaking(security));

        List<Throwable> failure = failureWithoutTheServerBeingHeard(() -> sender(NAMED, portOf(security), "", "",
                security).send(READER, SUBJECT, TEXT));

        assertTrue(failure.stream().anyMatch(cause -> cause instanceof SSLHandshakeException), failure.toString());
    }

    @ParameterizedTest
    @EnumSource(value = MailConfig.Security.class, names = {"STARTTLS", "SSL"})
    void aCertificateIsRefusedUnderANameItWasNotMadeOutToThoughItIsTrusted(MailConfig.Security security)
            throws Exception {
        assumeTheCertificateHasBeenMade();
        start(speaking(security));
        trustTheTestServer();

        // The certificate is made out to "localhost" alone, and the sender asked for the number.
        List<Throwable> failure = failureWithoutTheServerBeingHeard(() -> sender(LOOPBACK, portOf(security), "", "",
                security).send(READER, SUBJECT, TEXT));

        assertTrue(failure.stream().anyMatch(cause -> cause instanceof SSLHandshakeException
                && cause.getMessage().contains(LOOPBACK)), failure.toString());
    }

    @Test
    void anAddressTheServerRefusesEndsInMailExceptionAndTheLetterIsNeverWritten() throws Exception {
        try (ScriptedServer refusing = new ScriptedServer(SCRIPTED_PORT, "RCPT",
                "550 5.1.1 <" + READER + "> User unknown")) {
            List<Throwable> failure = failure(() -> sender(LOOPBACK, SCRIPTED_PORT, "", "", MailConfig.Security.NONE)
                    .send(READER, SUBJECT, TEXT));

            assertTrue(failure.stream().anyMatch(cause -> cause instanceof SendFailedException),
                    failure.toString());
            assertFalse(wordsOf(refusing.commands).contains("DATA"), refusing.commands.toString());
        }
    }

    @Test
    void aClosedPortEndsInMailExceptionWithoutWaitingForATimeout() throws Exception {
        try (ServerSocket free = new ServerSocket(CLOSED_PORT, 1, InetAddress.getByName(LOOPBACK))) {
            // Held for a moment and let go, so that the port is known to be closed.
        }
        Instant before = Instant.now();

        List<Throwable> failure = failure(() -> sender(LOOPBACK, CLOSED_PORT, "", "", MailConfig.Security.NONE)
                .send(READER, SUBJECT, TEXT));

        assertTrue(failure.stream().anyMatch(cause -> cause instanceof ConnectException), failure.toString());
        assertTrue(Duration.between(before, Instant.now()).toSeconds() < 5, "the sender waited for a timeout");
    }

    @Test
    void thePasswordIsInNoFailureAndNothingIsSaidOnTheConsole() throws Exception {
        start(plain());
        server.setUser(USER, "what-the-server-expects");
        ByteArrayOutputStream console = new ByteArrayOutputStream();
        PrintStream out = System.out;
        PrintStream err = System.err;
        System.setOut(new PrintStream(console, true, StandardCharsets.UTF_8));
        System.setErr(new PrintStream(console, true, StandardCharsets.UTF_8));
        try {
            // Made while the console is listened to, because that is when it picks where to write.
            SmtpMailSender sender = sender(LOOPBACK, SMTP_PORT, USER, PASSWORD, MailConfig.Security.NONE);
            for (Throwable cause : failure(() -> sender.send(READER, SUBJECT, TEXT))) {
                assertFalse(String.valueOf(cause.getMessage()).contains(PASSWORD), cause.toString());
            }
            sender(LOOPBACK, SMTP_PORT, USER, "what-the-server-expects", MailConfig.Security.NONE)
                    .send(READER, SUBJECT, TEXT);
        } finally {
            System.setOut(out);
            System.setErr(err);
        }

        String said = console.toString(StandardCharsets.UTF_8);
        assertFalse(said.contains(PASSWORD), said);
        // What a mail library traces when it is asked to, which is one way a password gets out.
        assertFalse(said.contains("DEBUG"), said);
    }

    private static void assumeTheCertificateHasBeenMade() {
        assumeTrue(certificate != null, "this Java has no keytool, so the certificate of the servers is missing");
    }

    private void start(ServerSetup setup) {
        server = new GreenMail(setup);
        server.start();
        // The reader has a mailbox of its own, so that the server does not make one and say so in the log.
        server.setUser(READER, "the-mailbox-of-the-reader");
    }

    /** A plain server. GreenMail offers STARTTLS on every server unless it is told not to. */
    private static ServerSetup plain() {
        return new ServerSetup(SMTP_PORT, LOOPBACK, ServerSetup.PROTOCOL_SMTP);
    }

    private static ServerSetup speaking(MailConfig.Security security) {
        return security == MailConfig.Security.SSL
                ? new ServerSetup(SMTPS_PORT, LOOPBACK, ServerSetup.PROTOCOL_SMTPS) : plain();
    }

    private static int portOf(MailConfig.Security security) {
        return security == MailConfig.Security.SSL ? SMTPS_PORT : SMTP_PORT;
    }

    private static SmtpMailSender sender(MailConfig.Security security) {
        return sender(LOOPBACK, SMTP_PORT, "", "", security);
    }

    private static SmtpMailSender sender(String host, int port, String user, String password,
                                         MailConfig.Security security) {
        return new SmtpMailSender(new MailConfig(host, port, user, password, SENDER, security));
    }

    /**
     * Makes this JVM trust the certificate of the servers of this test, as the trust store of whoever runs the
     * site would. {@link #stopTheServerAndTrustWhatWasTrustedBefore()} restores what was trusted before.
     */
    private void trustTheTestServer() throws Exception {
        KeyStore trusted = KeyStore.getInstance("PKCS12");
        try (InputStream in = Files.newInputStream(certificate)) {
            trusted.load(in, KEYSTORE_PASSWORD);
        }
        TrustManagerFactory managers = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());
        managers.init(trusted);
        SSLContext trusting = SSLContext.getInstance("TLS");
        trusting.init(null, managers.getTrustManagers(), null);
        trustBefore = SSLContext.getDefault();
        SSLContext.setDefault(trusting);
    }

    /** The one letter the server was handed, once it has had time to arrive. */
    private MimeMessage theLetter() throws Exception {
        assertTrue(server.waitForIncomingEmail(5_000, 1), "The letter did not arrive");
        MimeMessage[] received = server.getReceivedMessages();
        assertEquals(1, received.length);
        return received[0];
    }

    private static void assertArrivedAsWritten(MimeMessage letter) throws Exception {
        assertEquals(1, letter.getAllRecipients().length);
        assertEquals(READER, ((InternetAddress) letter.getAllRecipients()[0]).getAddress());
        assertEquals(SENDER, ((InternetAddress) letter.getFrom()[0]).getAddress());
        assertEquals(SUBJECT, letter.getSubject());
        assertEquals("text/plain; charset=UTF-8", letter.getContentType());
        assertEquals(TEXT, letter.getContent());
    }

    private void assertNothingArrived() throws Exception {
        assertFalse(server.waitForIncomingEmail(300, 1), "A letter arrived");
        assertEquals(0, server.getReceivedMessages().length);
    }

    /** What {@link MailSender#send} ended with, and every exception under it. */
    private static List<Throwable> failure(Runnable sending) {
        MailException failure = assertThrows(MailException.class, sending::run);
        List<Throwable> chain = new ArrayList<>();
        for (Throwable cause = failure; cause != null; cause = cause.getCause()) {
            chain.add(cause);
        }
        return chain;
    }

    /**
     * {@link #failure} for a letter the sender gave up on in the middle of a connection. No letter arrives, and
     * the threads of the test server are not heard in the log about the connection they lost, which is all a
     * server can say when a handshake is given up.
     */
    private List<Throwable> failureWithoutTheServerBeingHeard(Runnable sending) throws Exception {
        Thread.UncaughtExceptionHandler before = Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler((thread, complaint) -> {
            if (!thread.getName().startsWith(ServerSetup.PROTOCOL_SMTP)) {
                (before == null ? thread.getThreadGroup() : before).uncaughtException(thread, complaint);
            }
        });
        try {
            List<Throwable> failure = failure(sending);
            assertNothingArrived();
            return failure;
        } finally {
            Thread.setDefaultUncaughtExceptionHandler(before);
        }
    }

    /** The first word of every command the scripted server was given, such as EHLO or AUTH. */
    private static List<String> wordsOf(List<String> commands) {
        return commands.stream().map(command -> command.split(" ", 2)[0]).toList();
    }

    /**
     * A mail server that answers as it is told and keeps what was said to it. It offers a name and a password to
     * be asked for, and refuses them. It takes every letter, except that every command whose first word is
     * refusedWord is answered with refusal, when there are such; the letter itself is then never asked for.
     */
    private static final class ScriptedServer implements AutoCloseable {
        private final ServerSocket listener;
        private final Thread worker;
        private final String refusedWord;
        private final String refusal;
        final List<String> commands = new CopyOnWriteArrayList<>();

        ScriptedServer(int port, String refusedWord, String refusal) throws IOException {
            this.refusedWord = refusedWord;
            this.refusal = refusal;
            listener = new ServerSocket(port, 1, InetAddress.getByName(LOOPBACK));
            worker = new Thread(this::answer, "mail-server-of-the-test");
            worker.setDaemon(true);
            worker.start();
        }

        private void answer() {
            try {
                while (true) {
                    try (Socket socket = listener.accept()) {
                        socket.setSoTimeout(5_000);
                        BufferedReader in = new BufferedReader(new InputStreamReader(socket.getInputStream(),
                                StandardCharsets.ISO_8859_1));
                        BufferedWriter out = new BufferedWriter(new OutputStreamWriter(socket.getOutputStream(),
                                StandardCharsets.ISO_8859_1));
                        say(out, "220 blog.test, a mail server for a test");
                        boolean inLetter = false;
                        String line;
                        while ((line = in.readLine()) != null) {
                            if (inLetter) {
                                if (line.equals(".")) {
                                    inLetter = false;
                                    say(out, "250 the letter is taken");
                                }
                                continue;
                            }
                            commands.add(line);
                            String word = line.split(" ", 2)[0];
                            if (word.equals("DATA")) {
                                inLetter = true;
                                say(out, "354 the letter itself");
                            } else if (word.equals("QUIT")) {
                                say(out, "221 bye");
                                break;
                            } else if (word.equals("EHLO")) {
                                say(out, "250-blog.test");
                                say(out, "250-AUTH PLAIN LOGIN");
                                say(out, "250 8BITMIME");
                            } else if (word.equals("AUTH")) {
                                say(out, "535 5.7.8 These are not the name and the password");
                            } else {
                                say(out, word.equals(refusedWord) ? refusal : "250 taken");
                            }
                        }
                    }
                }
            } catch (IOException closed) {
                // The test closed the listener, or the connection was cut: there is nothing left to answer.
            }
        }

        private static void say(BufferedWriter out, String line) throws IOException {
            out.write(line + "\r\n");
            out.flush();
        }

        @Override
        public void close() throws IOException {
            listener.close();
            try {
                worker.join(6_000);
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
            }
        }
    }
}
