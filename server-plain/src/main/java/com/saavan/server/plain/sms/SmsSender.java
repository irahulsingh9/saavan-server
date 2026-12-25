package com.saavan.server.plain.sms;

public interface SmsSender {
    void send(String phone, String message);
}
