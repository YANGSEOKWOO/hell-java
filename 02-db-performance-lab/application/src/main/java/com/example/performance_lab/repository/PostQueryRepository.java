package com.example.performance_lab.repository;

import com.example.performance_lab.dto.PostSort;
import com.example.performance_lab.dto.SearchType;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 목록·검색 조회. SQL은 고정 조각만 이어 붙이고 값은 모두 바인딩한다.
 * id는 TSID라 PK 역순이 최신순이다. 좋아요순은 idx_posts_like(like_count, id)를 역순으로 읽는다.
 */
@Repository
@RequiredArgsConstructor
public class PostQueryRepository {

    private static final String SELECT_COLUMNS =
            "SELECT p.id, p.title, m.name AS author, p.thumbnail_key, p.like_count, p.view_count, p.created_at";

    private final JdbcClient jdbc;

    public List<PostRow> findPage(PostListQuery q) {
        List<String> where = new ArrayList<>();
        Map<String, Object> params = new HashMap<>();
        where.add("p.deleted_at IS NULL");
        where.add("p.id < :untilId");
        params.put("untilId", q.untilId());

        String from = " FROM posts p JOIN members m ON m.id = p.member_id";
        if (q.searchType() == SearchType.AUTHOR) {
            // 이름은 unique라 회원 하나로 정해진다. idx_posts_member(member_id, id)로 최신순을 읽는다
            where.add("p.member_id = (SELECT id FROM members WHERE name = :keyword)");
            params.put("keyword", q.keyword());
        } else if (q.searchType() == SearchType.TAG) {
            // (post_id, tag)가 PK라 같은 글이 두 번 나오지 않는다
            from += " JOIN post_tags t ON t.post_id = p.id AND t.tag = :keyword";
            params.put("keyword", q.keyword());
        }
        if (q.periodStart() != null) {
            where.add("p.created_at >= :periodStart");
            params.put("periodStart", Timestamp.from(q.periodStart()));
        }
        boolean likes = q.sort() == PostSort.LIKES;
        if (q.lastId() != null) {
            if (likes) {
                where.add("(p.like_count < :lastLike OR (p.like_count = :lastLike AND p.id < :lastId))");
                params.put("lastLike", q.lastLikeCount());
            } else {
                where.add("p.id < :lastId");
            }
            params.put("lastId", q.lastId());
        }

        String sql = SELECT_COLUMNS + from + " WHERE " + String.join(" AND ", where)
                + (likes ? " ORDER BY p.like_count DESC, p.id DESC" : " ORDER BY p.id DESC")
                + " LIMIT :limit";
        params.put("limit", q.limit());
        return jdbc.sql(sql).params(params).query(ROW).list();
    }

    /** upperId 미만 최신 size행의 범위. PK 역순으로 size행만 읽는다 */
    public RangeBounds rangeBounds(long upperId, int size) {
        return jdbc.sql("""
                        SELECT COUNT(*) AS n, MIN(id) AS lo, MIN(created_at) AS lo_at
                        FROM (SELECT id, created_at FROM posts WHERE id < :upper ORDER BY id DESC LIMIT :size) r
                        """)
                .param("upper", upperId)
                .param("size", size)
                .query((rs, n) -> new RangeBounds(rs.getInt("n"),
                        rs.getObject("lo", Long.class),
                        rs.getTimestamp("lo_at") == null ? null : rs.getTimestamp("lo_at").toInstant()))
                .single();
    }

    public boolean existsBelow(long id) {
        return jdbc.sql("SELECT EXISTS(SELECT 1 FROM posts WHERE id < :id)").param("id", id)
                .query(Boolean.class).single();
    }

    /**
     * 한 구간(lowId 이상 upperId 미만) 안에서 검색어가 들어 있는 글. PK 범위로 최대 구간 크기만큼만 읽는다.
     * LIKE '%q%'는 B-tree 인덱스를 못 쓰므로 범위를 좁혀 비용을 묶는다.
     */
    public List<PostRow> findRangeMatches(SearchType type, String keyword, PostSort sort, Instant periodStart,
                                          long lowId, long upperId) {
        Map<String, Object> params = new HashMap<>();
        params.put("low", lowId);
        params.put("upper", upperId);
        params.put("keyword", "%" + escapeLike(keyword) + "%");
        String match = switch (type) {
            case TITLE -> "p.title LIKE :keyword";
            case CONTENT -> "p.content LIKE :keyword";
            case TITLE_CONTENT -> "(p.title LIKE :keyword OR p.content LIKE :keyword)";
            default -> throw new IllegalArgumentException("구간 검색이 아닙니다: " + type);
        };
        String period = "";
        if (periodStart != null) {
            period = " AND p.created_at >= :periodStart";
            params.put("periodStart", Timestamp.from(periodStart));
        }
        String sql = SELECT_COLUMNS + " FROM posts p JOIN members m ON m.id = p.member_id"
                + " WHERE p.id >= :low AND p.id < :upper AND p.deleted_at IS NULL AND " + match + period
                + (sort == PostSort.LIKES ? " ORDER BY p.like_count DESC, p.id DESC" : " ORDER BY p.id DESC");
        return jdbc.sql(sql).params(params).query(ROW).list();
    }

    /** 검색어 안의 %, _ 를 글자 그대로 찾게 한다 (MySQL 기본 이스케이프 문자 \) */
    private static String escapeLike(String s) {
        return s.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
    }

    static final RowMapper<PostRow> ROW = (rs, n) -> new PostRow(
            rs.getLong("id"),
            rs.getString("title"),
            rs.getString("author"),
            rs.getString("thumbnail_key"),
            rs.getInt("like_count"),
            rs.getInt("view_count"),
            rs.getTimestamp("created_at").toInstant());
}
