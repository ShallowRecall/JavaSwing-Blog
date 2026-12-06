package com.zyproject.jdbc;

import com.zyproject.domain.Tag;
import com.zyproject.repository.TagRepository;

import javax.sql.DataSource;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;

public final class JdbcTagRepository implements TagRepository {
    private final DataSource dataSource;

    public JdbcTagRepository(DataSource dataSource) {
        this.dataSource = dataSource;
    }

    @Override
    public List<Tag> findAll() {
        List<Tag> result = new ArrayList<>();
        String sql = "select id, name, alias, description from tags order by name";
        try (var connection = JdbcSupport.connection(dataSource);
             var statement = connection.prepareStatement(sql);
             var rs = statement.executeQuery()) {
            while (rs.next()) {
                result.add(new Tag(rs.getLong("id"), rs.getString("name"),
                        rs.getString("alias"), rs.getString("description")));
            }
            return result;
        } catch (SQLException e) {
            throw JdbcSupport.failure("list tags", e);
        }
    }
}
