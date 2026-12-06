package com.example.performance_lab.repository;

import com.example.performance_lab.domain.Record;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.sql.Timestamp;
import java.util.Optional;


@Repository
@RequiredArgsConstructor
public class RecordRepository {

    private final JdbcClient jdbcClient;


    public void save(Record record){
        int result = jdbcClient.sql("""
                INSERT INTO records (id, title, content, category , created_at)
                VALUES (:id, :title, :content, :category, :createdAt)
                """)
                .param("id", record.getId())
                .param("title", record.getTitle())
                .param("content", record.getContent())
                .param("category", record.getCategory())
                .param("createdAt", Timestamp.from(record.getCreatedAt()))
                .update();
    }

    public Optional<Record> findById(Long id){
        return jdbcClient.sql("SELECT * FROM records WHERE id = :id")
                .param("id", id)
                .query(ROW_MAPPER)
                .optional();

    }

    private static final RowMapper<Record> ROW_MAPPER = (rs, rowNum) -> Record.of(
            rs.getLong("id"),
            rs.getString("title"),
            rs.getString("content"),
            rs.getString("category"),
            rs.getTimestamp("created_at").toInstant()
    );


}
