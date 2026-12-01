package com.example.demo.controller;

import com.example.demo.dto.BoardRequest;
import com.example.demo.entity.Board;
import com.example.demo.service.BoardService;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/boards")
public class BoardController {
    private final BoardService boardService;

    public BoardController (BoardService boardService){
        this.boardService = boardService;
    }

    @PostMapping
    public Board createBoard(@RequestBody BoardRequest request){
        return boardService.createBoard(request.title(), request.content());
    }

    @GetMapping
    public List<Board> getBoards(){
        return boardService.getBoards();
    }

    @GetMapping("/{id}")
    public Board getBoard(@PathVariable Long id){
        return boardService.getBoard(id);
    }

    @DeleteMapping("/{id}")
    public void deleteBoard(@PathVariable Long id){
        boardService.deleteBoard(id);
    }
}
