package com.zyproject.site;

import java.net.InetAddress;
import java.net.UnknownHostException;
import java.util.regex.Pattern;

/**
 * An address, or every address of a range in the notation of CIDR such as 203.0.113.0/24; either IP version.
 * Only literals are read, so no name is ever looked up.
 */
public record AddressRange(InetAddress network, int prefix) {
    /** What the JDK turns into an address without asking anyone: four numbers, or hexadecimal groups and colons. */
    private static final Pattern LITERAL = Pattern.compile("[0-9]{1,3}(?:\\.[0-9]{1,3}){3}|[0-9A-Fa-f]*:[0-9A-Fa-f:.]*");

    /** The address the text writes, or null for anything else, a name included. */
    static InetAddress address(String text) {
        String value = text.strip();
        if (!LITERAL.matcher(value).matches()) {
            return null;
        }
        try {
            return InetAddress.getByName(value);
        } catch (UnknownHostException notAnAddress) {
            return null;
        }
    }

    /**
     * The address or range the text names, or null for anything else. A range whose address has bits beyond its
     * prefix, as 203.0.113.9/24 does, is refused rather than read as the network it lies in.
     */
    static AddressRange parse(String text) {
        String value = text.strip();
        int slash = value.indexOf('/');
        InetAddress network = address(slash < 0 ? value : value.substring(0, slash));
        if (network == null) {
            return null;
        }
        int width = network.getAddress().length * 8;
        if (slash < 0) {
            return new AddressRange(network, width);
        }
        String bits = value.substring(slash + 1);
        if (!bits.matches("[0-9]{1,3}")) {
            return null;
        }
        int prefix = Integer.parseInt(bits);
        return prefix <= width && aligned(network, prefix) ? new AddressRange(network, prefix) : null;
    }

    /** Whether every bit of the address past the prefix is zero, as it is in the address of a network. */
    private static boolean aligned(InetAddress address, int prefix) {
        byte[] bits = address.getAddress();
        for (int bit = prefix; bit < bits.length * 8; bit++) {
            if ((bits[bit / 8] & (0x80 >> (bit % 8))) != 0) {
                return false;
            }
        }
        return true;
    }

    /** Whether the address lies in the range. An address of the other IP version never does. */
    public boolean contains(InetAddress address) {
        byte[] network = this.network.getAddress();
        byte[] other = address.getAddress();
        if (network.length != other.length) {
            return false;
        }
        for (int bit = 0; bit < prefix; bit++) {
            int mask = 0x80 >> (bit % 8);
            if ((network[bit / 8] & mask) != (other[bit / 8] & mask)) {
                return false;
            }
        }
        return true;
    }
}
