package com.saavan.server.spring.sms;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class ConsoleSmsSender implements SmsSender {

    private static final Logger log = LoggerFactory.getLogger(ConsoleSmsSender.class);

    @Override
    public void send(String phone, String message) {
        boolean show = "true".equalsIgnoreCase(
            System.getProperty("saavan.sms.showOtp",
                System.getenv().getOrDefault("SAAVAN_SMS_SHOW_OTP", "false")));
        String safe = show ? message : message.replaceAll("\\d{4,8}", "******");
        log.info("[SMS->{}] {}", maskPhone(phone), safe);
    }

    private static String maskPhone(String phone) {
        if (phone == null || phone.length() < 4) return "****";
        return "****" + phone.substring(phone.length() - 4);
    }
}
