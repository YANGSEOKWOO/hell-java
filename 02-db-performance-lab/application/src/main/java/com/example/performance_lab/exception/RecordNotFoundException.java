package com.example.performance_lab.exception;

public class RecordNotFoundException extends RuntimeException {
    public RecordNotFoundException(Long id){
        super("Record를 찾을 수 없습니다. id= " + id);
    }
}
