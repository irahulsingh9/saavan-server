package com.saavan.server.spring.config;

import com.saavan.server.spring.sms.ConsoleSmsSender;
import com.saavan.server.spring.sms.Fast2SmsSender;
import com.saavan.server.spring.sms.SmppSmsSender;
import com.saavan.server.spring.sms.SmsSender;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class SmsConfig {
    @Bean
    public SmsSender smsSender() {
        String fast2 = System.getenv("FAST2SMS_API_KEY");
        if (fast2 == null || fast2.isBlank()) fast2 = System.getProperty("fast2sms.api.key");
        if (fast2 != null && !fast2.isBlank()) {
            return new Fast2SmsSender(fast2.trim());
        }
        String provider = System.getProperty("sms.provider", "console");
        if ("smpp".equalsIgnoreCase(provider)) {
            return new SmppSmsSender();
        }
        return new ConsoleSmsSender();
    }
}