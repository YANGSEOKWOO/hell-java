package com.example.performance_lab.service;

import com.example.performance_lab.domain.Record;
import com.example.performance_lab.exception.RecordNotFoundException;
import com.example.performance_lab.repository.RecordRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.util.Optional;

@Service
@RequiredArgsConstructor
public class RecordService {

    private final RecordRepository recordRepository;
    private final Clock clock;

    public Record createRecord(String title, String content, String category){
            Record record = Record.create(title, content, category, clock);
            recordRepository.save(record);
            return record;
        };
    public Record getRecord(Long id){
        return recordRepository.findById(id).orElseThrow(() -> new RecordNotFoundException(id));

    }
}
