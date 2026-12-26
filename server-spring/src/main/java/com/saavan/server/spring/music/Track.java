package com.saavan.server.spring.music;

public record Track(long id, String title, String artist, String album, int durationSeconds, String fileName) {
}
