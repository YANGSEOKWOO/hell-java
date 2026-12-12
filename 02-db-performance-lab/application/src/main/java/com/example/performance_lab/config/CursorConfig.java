package com.example.performance_lab.config;

import com.example.performance_lab.cursor.CursorCodec;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class CursorConfig {

    @Bean
    public CursorCodec cursorCodec(BlogProperties props) {
        return new CursorCodec(props.cursor().secret());
    }
}
