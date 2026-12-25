package com.saavan.server.spring.sms;

public class ConsoleSmsSender implements SmsSender {
    @Override
    public void send(String phone, String message) {
        System.out.println("[SMS->" + phone + "] " + message);
    }
}
