package com.saavan.server.micronaut.sms;

import java.io.*;
import java.net.Socket;
import java.nio.charset.StandardCharsets;

public class SmppSmsSender implements SmsSender {
    private final String host, systemId, password, sourceAddr;
    private final int port;

    public SmppSmsSender() {
        host = System.getProperty("smpp.host", "127.0.0.1");
        port = Integer.parseInt(System.getProperty("smpp.port", "2775"));
        systemId = System.getProperty("smpp.systemId", "saavan");
        password = System.getProperty("smpp.password", "");
        sourceAddr = System.getProperty("smpp.sourceAddr", "SAVAN");
    }

    @Override
    public void send(String phone, String message) {
        try (Socket socket = new Socket(host, port)) {
            socket.setSoTimeout(10000);
            DataOutputStream out = new DataOutputStream(socket.getOutputStream());
            DataInputStream in = new DataInputStream(socket.getInputStream());
            int seq = 1;
            byte[] bind = buildBindTransmitter(seq++, systemId, password);
            out.write(bind); out.flush();
            PduResp br = readPdu(in);
            if (br.commandStatus != 0) throw new IOException("bind failed " + br.commandStatus);
            byte[] submit = buildSubmitSm(seq++, sourceAddr, phone, message);
            out.write(submit); out.flush();
            PduResp sr = readPdu(in);
            if (sr.commandStatus != 0) throw new IOException("submit failed " + sr.commandStatus);
            byte[] unbind = buildUnbind(seq++);
            out.write(unbind); out.flush();
            try { readPdu(in); } catch (Exception ignored) {}
        } catch (Exception e) {
            System.err.println("SMPP send failed (" + e.getMessage() + "); falling back to console.");
            new ConsoleSmsSender().send(phone, message);
        }
    }

    private byte[] buildBindTransmitter(int seq, String sid, String pw) {
        ByteArrayOutputStream body = new ByteArrayOutputStream();
        writeCString(body, sid); writeCString(body, pw); writeCString(body, "SMPP");
        body.write(0x34); body.write(0x00); body.write(0x00); writeCString(body, "");
        return wrapPdu(0x00000002, 0, seq, body.toByteArray());
    }

    private byte[] buildSubmitSm(int seq, String src, String dst, String msg) {
        ByteArrayOutputStream body = new ByteArrayOutputStream();
        writeCString(body, "");
        body.write(0x00); body.write(0x00); writeCString(body, src);
        body.write(0x01); body.write(0x01); writeCString(body, dst);
        body.write(0x00); body.write(0x00); body.write(0x00);
        writeCString(body, ""); writeCString(body, "");
        body.write(0x00); body.write(0x00); body.write(0x00); body.write(0x00);
        byte[] mb = msg.getBytes(StandardCharsets.UTF_8);
        body.write(mb.length); body.write(mb, 0, mb.length);
        return wrapPdu(0x00000004, 0, seq, body.toByteArray());
    }

    private byte[] buildUnbind(int seq) { return wrapPdu(0x00000006, 0, seq, new byte[0]); }

    private byte[] wrapPdu(int cmdId, int status, int seq, byte[] body) {
        int len = 16 + body.length;
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        writeInt(out, len); writeInt(out, cmdId); writeInt(out, status); writeInt(out, seq);
        out.write(body, 0, body.length);
        return out.toByteArray();
    }

    private PduResp readPdu(DataInputStream in) throws IOException {
        int len = in.readInt();
        int cmdId = in.readInt();
        int status = in.readInt();
        int seq = in.readInt();
        byte[] rest = new byte[len - 16];
        if (rest.length > 0) in.readFully(rest);
        return new PduResp(cmdId, status, seq);
    }

    private void writeInt(ByteArrayOutputStream out, int v) {
        out.write((v >>> 24) & 0xFF); out.write((v >>> 16) & 0xFF);
        out.write((v >>> 8) & 0xFF); out.write(v & 0xFF);
    }

    private void writeCString(ByteArrayOutputStream out, String s) {
        byte[] b = s.getBytes(StandardCharsets.UTF_8);
        out.write(b, 0, b.length); out.write(0);
    }

    private static class PduResp { int commandId, commandStatus, sequenceNumber; PduResp(int c,int s,int seq){commandId=c;commandStatus=s;sequenceNumber=seq;} }
}
