package com.saavan.server.micronaut.sms;

public interface SmsSender {
    void send(String phone, String message);
}
