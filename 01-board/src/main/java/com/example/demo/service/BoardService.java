package com.example.demo.service;

import com.example.demo.entity.Board;
import com.example.demo.repository.BoardRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Optional;

@Service
public class BoardService {
    private BoardRepository boardRepository;

    public BoardService(BoardRepository boardRepository){
        this.boardRepository = boardRepository;
    }

    @Transactional
    public Board createBoard(String title, String content){
        Board board = new Board(title, content);
        return boardRepository.save(board);
    }

    @Transactional(readOnly = true)
    public List<Board> getBoards(){
        List<Board> boards = boardRepository.findByDeletedAtIsNull();
        return boards;
    }

    @Transactional(readOnly = true)
    public Board getBoard(Long id){
        return boardRepository.findByIdAndDeletedAtIsNull(id).orElseThrow(() -> new IllegalArgumentException("게시판 X"));
    }

    @Transactional
    public void deleteBoard(Long id){
        Board board = boardRepository.findByIdAndDeletedAtIsNull(id).orElseThrow(() -> new IllegalArgumentException("삭제할 게시판 X"));
        board.deleteBoard();
    }

}
