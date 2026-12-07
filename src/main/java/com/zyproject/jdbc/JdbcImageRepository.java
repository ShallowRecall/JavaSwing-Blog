package com.zyproject.jdbc;

import com.zyproject.domain.Image;
import com.zyproject.repository.ImageRepository;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.Optional;

public final class JdbcImageRepository implements ImageRepository {
    private static final String INSERT = "insert into images(name, content_type, size, content) values (?, ?, ?, ?)";
    private static final String SELECT = "select name, content_type, content from images where id=?";

    private final DataSource dataSource;

    public JdbcImageRepository(DataSource dataSource) {
        this.dataSource = dataSource;
    }

    @Override
    public Image save(Image image) {
        try (Connection connection = JdbcSupport.connection(dataSource);
             PreparedStatement statement = connection.prepareStatement(INSERT, Statement.RETURN_GENERATED_KEYS)) {
            statement.setString(1, image.name());
            statement.setString(2, image.contentType());
            statement.setInt(3, image.size());
            statement.setBytes(4, image.content());
            statement.executeUpdate();
            try (ResultSet keys = statement.getGeneratedKeys()) {
                if (!keys.next()) {
                    throw new IllegalStateException("Database did not return an image id");
                }
                return new Image(keys.getLong(1), image.name(), image.contentType(), image.content());
            }
        } catch (SQLException e) {
            throw JdbcSupport.failure("save image", e);
        }
    }

    @Override
    public Optional<Image> findById(long id) {
        try (Connection connection = JdbcSupport.connection(dataSource);
             PreparedStatement statement = connection.prepareStatement(SELECT)) {
            statement.setLong(1, id);
            try (ResultSet rs = statement.executeQuery()) {
                return rs.next() ? Optional.of(new Image(id, rs.getString("name"), rs.getString("content_type"),
                        rs.getBytes("content"))) : Optional.empty();
            }
        } catch (SQLException e) {
            throw JdbcSupport.failure("find image", e);
        }
    }
}
