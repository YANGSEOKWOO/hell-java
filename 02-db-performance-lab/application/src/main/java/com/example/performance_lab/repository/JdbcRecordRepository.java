package com.example.performance_lab.repository;

import com.example.performance_lab.domain.Record;
import com.example.performance_lab.dto.SearchScope;
import com.example.performance_lab.dto.SortOrder;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.sql.Timestamp;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;


@Repository
@RequiredArgsConstructor
public class JdbcRecordRepository implements RecordRepository {

    private final JdbcClient jdbcClient;

    @Override
    public void save(Record record){
        jdbcClient.sql("""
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

    @Override
    public Optional<Record> findById(Long id){
        return jdbcClient.sql("SELECT * FROM records WHERE id = :id")
                .param("id", id)
                .query(ROW_MAPPER)
                .optional();
    }

    /*
     * id는 TSID(시간순)라서 ORDER BY id가 곧 기록 순서다. created_at 정렬 인덱스가 따로 필요 없다.
     * 커서는 마지막으로 본 id다. OFFSET과 달리 앞쪽 글을 다시 읽지 않는다.
     * category = ? 는 idx_records_category(category)를 탄다. 보조 인덱스 끝에 PK(id)가 붙어 있어서
     * 같은 분류 안에서는 이미 id 순으로 정렬돼 있다(filesort 없음).
     * LIKE '%q%'는 앞부분이 고정되지 않아 B-tree 인덱스를 못 쓴다. 분류 인덱스나 PK 순서로 읽으며 거른다.
     * SQL은 고정 조각만 이어 붙이고 값은 모두 바인딩한다.
     */
    @Override
    public List<RecordSummary> findPage(String category, SearchScope scope, String keyword,
                                 SortOrder sort, Long cursorId, int limit) {
        boolean latest = sort == SortOrder.LATEST;
        List<String> where = new ArrayList<>();
        Map<String, Object> params = new HashMap<>();

        if (category != null) {
            where.add("category = :category");
            params.put("category", category);
        }
        if (keyword != null) {
            params.put("keyword", "%" + escapeLike(keyword) + "%");
            where.add(switch (scope) {
                case TITLE -> "title LIKE :keyword";
                case CONTENT -> "content LIKE :keyword";
                case TITLE_CONTENT -> "(title LIKE :keyword OR content LIKE :keyword)";
            });
        }
        if (cursorId != null) {
            where.add(latest ? "id < :cursorId" : "id > :cursorId");
            params.put("cursorId", cursorId);
        }

        String sql = "SELECT id, title, category, created_at, LEFT(content, 100) AS summary FROM records"
                + (where.isEmpty() ? "" : " WHERE " + String.join(" AND ", where))
                + (latest ? " ORDER BY id DESC" : " ORDER BY id ASC")
                + " LIMIT :limit";
        params.put("limit", limit);

        return jdbcClient.sql(sql)
                .params(params)
                .query(SUMMARY_MAPPER)
                .list();
    }

    /** 검색어 안의 %, _ 를 글자 그대로 찾게 한다 (MySQL 기본 이스케이프 문자 \). */
    private static String escapeLike(String s) {
        return s.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
    }

    private static final RowMapper<RecordSummary> SUMMARY_MAPPER = (rs, rowNum) -> new RecordSummary(
            rs.getLong("id"),
            rs.getString("title"),
            rs.getString("category"),
            rs.getString("summary"),
            rs.getTimestamp("created_at").toInstant()
    );

    private static final RowMapper<Record> ROW_MAPPER = (rs, rowNum) -> Record.of(
            rs.getLong("id"),
            rs.getString("title"),
            rs.getString("content"),
            rs.getString("category"),
            rs.getTimestamp("created_at").toInstant()
    );
}
