package com.example.performance_lab.domain;

import com.github.f4b6a3.tsid.TsidCreator;
import lombok.Getter;
import org.apache.juli.logging.Log;

import java.time.Clock;
import java.time.Instant;

@Getter
public class Record {

    private static final int TITLE_MAX = 100;
    private static final int CATEGORY_MAX = 50;

    private final Long id;
    private final String title;
    private final String content;
    private final String category;
    private final Instant createdAt;

    private Record(Long id, String title, String content, String category, Instant createdAt){
        if (id == null) throw  new IllegalArgumentException("id 필수");
        this.id = id;
        this.title = requireText(title, "title", TITLE_MAX);
        this.content = requireText(content, "content", Integer.MAX_VALUE);
        this.category = requireText(category, "category", CATEGORY_MAX);
        if (createdAt == null) throw new IllegalArgumentException("createdAt은 필수입니다.");
        this.createdAt = createdAt;
    }

    public static Record create(String title, String content, String category, Clock clock){
        return new Record(TsidCreator.getTsid().toLong(), title, content, category, Instant.now(clock));
    }

    public static Record of(Long id, String title, String content, String category, Instant createdAt){
        return new Record(id, title, content, category, createdAt);
    }

    private static String requireText(String value, String name, int maxLength){
        if (value == null || value.isBlank()){
            throw new IllegalArgumentException(name + "은(는) 비어있을 수 없습니다.");
        }
        if (value.length() > maxLength){
            throw new IllegalArgumentException(name + "은(는) " + maxLength + "자 이하여야 합니다.");
        }
        return value;
    }
}
