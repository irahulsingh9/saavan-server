package com.saavan.server.spring.sms;

import org.springframework.stereotype.Component;
import java.io.*;
import java.net.Socket;
import java.nio.charset.StandardCharsets;

@Component("smppSmsSender")
public class SmppSmsSender implements SmsSender {

    private final String host;
    private final int port;
    private final String systemId;
    private final String password;
    private final String sourceAddr;

    public SmppSmsSender() {
        this.host = System.getProperty("smpp.host", "127.0.0.1");
        this.port = Integer.parseInt(System.getProperty("smpp.port", "2775"));
        this.systemId = System.getProperty("smpp.systemId", "saavan");
        this.password = System.getProperty("smpp.password", "");
        this.sourceAddr = System.getProperty("smpp.sourceAddr", "SAVAN");
    }

    @Override
    public void send(String phone, String message) {
        try (Socket socket = new Socket(host, port)) {
            socket.setSoTimeout(10000);
            DataOutputStream out = new DataOutputStream(socket.getOutputStream());
            DataInputStream in = new DataInputStream(socket.getInputStream());

            int seq = 1;
            // Bind Transmitter
            byte[] bind = buildBindTransmitter(seq++, systemId, password);
            out.write(bind); out.flush();
            PduResp bindResp = readPdu(in);
            if (bindResp.commandStatus != 0) {
                throw new IOException("SMPP bind failed: " + bindResp.commandStatus);
            }

            // Submit Sm
            byte[] submit = buildSubmitSm(seq++, sourceAddr, phone, message);
            out.write(submit); out.flush();
            PduResp submitResp = readPdu(in);
            if (submitResp.commandStatus != 0) {
                throw new IOException("SMPP submit_sm failed: " + submitResp.commandStatus);
            }

            // Unbind
            byte[] unbind = buildUnbind(seq++);
            out.write(unbind); out.flush();
            try { readPdu(in); } catch (Exception ignored) {}
        } catch (Exception e) {
            System.err.println("SMPP send failed (" + e.getMessage() + "); falling back to console.");
            new ConsoleSmsSender().send(phone, message);
        }
    }

    private byte[] buildBindTransmitter(int seq, String systemId, String password) {
        ByteArrayOutputStream body = new ByteArrayOutputStream();
        writeCString(body, systemId);
        writeCString(body, password);
        writeCString(body, "SMPP"); // system_type
        body.write(0x34); // interface_version
        body.write(0x00); // addr_ton
        body.write(0x00); // addr_npi
        writeCString(body, ""); // address_range
        return wrapPdu(0x00000002, 0, seq, body.toByteArray());
    }

    private byte[] buildSubmitSm(int seq, String src, String dst, String msg) {
        ByteArrayOutputStream body = new ByteArrayOutputStream();
        writeCString(body, ""); // service_type
        body.write(0x00); // source_addr_ton
        body.write(0x00); // source_addr_npi
        writeCString(body, src);
        body.write(0x01); // dest_addr_ton (international)
        body.write(0x01); // dest_addr_npi (isdn)
        writeCString(body, dst);
        body.write(0x00); // esm_class
        body.write(0x00); // protocol_id
        body.write(0x00); // priority_flag
        writeCString(body, ""); // schedule_delivery_time
        writeCString(body, ""); // validity_period
        body.write(0x00); // registered_delivery
        body.write(0x00); // replace_if_present_flag
        body.write(0x00); // data_coding
        body.write(0x00); // sm_default_msg_id
        byte[] msgBytes = msg.getBytes(StandardCharsets.UTF_8);
        body.write(msgBytes.length);
        body.write(msgBytes, 0, msgBytes.length);
        return wrapPdu(0x00000004, 0, seq, body.toByteArray());
    }

    private byte[] buildUnbind(int seq) {
        return wrapPdu(0x00000006, 0, seq, new byte[0]);
    }

    private byte[] wrapPdu(int commandId, int commandStatus, int seq, byte[] body) {
        int len = 16 + body.length;
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        writeInt(out, len);
        writeInt(out, commandId);
        writeInt(out, commandStatus);
        writeInt(out, seq);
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
        out.write((v >>> 24) & 0xFF);
        out.write((v >>> 16) & 0xFF);
        out.write((v >>> 8) & 0xFF);
        out.write(v & 0xFF);
    }

    private void writeCString(ByteArrayOutputStream out, String s) {
        byte[] b = s.getBytes(StandardCharsets.UTF_8);
        out.write(b, 0, b.length);
        out.write(0);
    }

    private static class PduResp {
        int commandId, commandStatus, sequenceNumber;
        PduResp(int c, int s, int seq) { commandId = c; commandStatus = s; sequenceNumber = seq; }
    }
}
