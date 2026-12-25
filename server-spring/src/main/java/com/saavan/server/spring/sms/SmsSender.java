package com.saavan.server.spring.sms;

public interface SmsSender {
    void send(String phone, String message);
}
