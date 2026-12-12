package com.example.performance_lab.dto;

public enum SearchType {
    TITLE, CONTENT, TITLE_CONTENT, AUTHOR, TAG;

    /** 제목·내용 검색은 1만 행 구간 LIKE로 찾는다 */
    public boolean isRangeSearch() {
        return this == TITLE || this == CONTENT || this == TITLE_CONTENT;
    }
}
