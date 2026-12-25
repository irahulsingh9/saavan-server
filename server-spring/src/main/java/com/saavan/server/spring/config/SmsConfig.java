package com.saavan.server.spring.config;

import com.saavan.server.spring.sms.ConsoleSmsSender;
import com.saavan.server.spring.sms.SmppSmsSender;
import com.saavan.server.spring.sms.SmsSender;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class SmsConfig {
    @Bean
    public SmsSender smsSender() {
        String provider = System.getProperty("sms.provider", "console");
        if ("smpp".equalsIgnoreCase(provider)) {
            return new SmppSmsSender();
        }
        return new ConsoleSmsSender();
    }
}
