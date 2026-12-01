package com.example.demo.entity;

import jakarta.persistence.*;
import lombok.Getter;

import java.time.LocalDateTime;

@Entity
@Getter
public class Board {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false)
    private String title;

    @Column(nullable = false)
    private String content;

    private LocalDateTime createdAt;
    private LocalDateTime deletedAt;

    // JPA가 엔티티를 생성하기 위해
    protected Board(){};
    public Board(String title, String content){
        this.title= title;
        this.content = content;
        this.createdAt = LocalDateTime.now();
    };

    public void deleteBoard(){
        this.deletedAt = LocalDateTime.now();
    }

}
