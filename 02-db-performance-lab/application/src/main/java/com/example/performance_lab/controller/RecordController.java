package com.example.performance_lab.controller;

import com.example.performance_lab.domain.Record;
import com.example.performance_lab.dto.RecordCreateRequest;
import com.example.performance_lab.dto.RecordPageResponse;
import com.example.performance_lab.dto.SearchScope;
import com.example.performance_lab.dto.SortOrder;
import com.example.performance_lab.dto.RecordResponse;
import com.example.performance_lab.service.RecordService;
import com.github.f4b6a3.tsid.Tsid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/records")
@RequiredArgsConstructor
public class RecordController {

    private final RecordService recordService;

    @PostMapping
    public ResponseEntity<RecordResponse> create(@RequestBody RecordCreateRequest request){
        Record record = recordService.createRecord(request.title(), request.content(), request.category());
        RecordResponse response = RecordResponse.from(record);

        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    @GetMapping
    public RecordPageResponse list(@RequestParam(required = false) String category,
                                   @RequestParam(required = false) String q,
                                   @RequestParam(required = false) SearchScope scope,
                                   @RequestParam(defaultValue = "LATEST") SortOrder sort,
                                   @RequestParam(required = false) String cursor) {
        return recordService.listRecords(category, scope, q, sort, cursor);
    }

    @GetMapping("/{id}")
    public RecordResponse get(@PathVariable String id){
        Record record = recordService.getRecord(Tsid.from(id).toLong());
        return RecordResponse.from(record);
    }

    @GetMapping("/ping")
    public String ping() {
        return "pong";                                              // 200, DB 접근 없음
    }
}
