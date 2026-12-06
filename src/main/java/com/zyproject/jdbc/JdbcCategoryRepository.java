package com.zyproject.jdbc;

import com.zyproject.domain.Category;
import com.zyproject.repository.CategoryRepository;

import javax.sql.DataSource;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;

public final class JdbcCategoryRepository implements CategoryRepository {
    private final DataSource dataSource;

    public JdbcCategoryRepository(DataSource dataSource) {
        this.dataSource = dataSource;
    }

    @Override
    public List<Category> findAll() {
        List<Category> result = new ArrayList<>();
        String sql = "select id, name, alias, description from categories order by name";
        try (var connection = JdbcSupport.connection(dataSource);
             var statement = connection.prepareStatement(sql);
             var rs = statement.executeQuery()) {
            while (rs.next()) {
                result.add(new Category(rs.getLong("id"), rs.getString("name"),
                        rs.getString("alias"), rs.getString("description")));
            }
            return result;
        } catch (SQLException e) {
            throw JdbcSupport.failure("list categories", e);
        }
    }
}
