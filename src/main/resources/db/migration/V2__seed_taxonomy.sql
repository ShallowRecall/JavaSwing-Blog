INSERT INTO roles (name) VALUES ('ADMIN'), ('AUTHOR'), ('READER');
INSERT INTO categories (name, alias, description) VALUES
    ('学习笔记', '学习', '用于存放学习笔记类文章'),
    ('日常分享', '日常', '用于存放日常生活类文章');
INSERT INTO tags (name, alias, description) VALUES
    ('Java', 'java', 'Java 编程相关文章'),
    ('生活', 'life', '日常生活相关文章');
