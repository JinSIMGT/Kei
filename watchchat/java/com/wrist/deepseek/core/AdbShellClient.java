package com.wrist.deepseek.core;

import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.Base64;

import java.io.ByteArrayOutputStream;
import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.math.BigInteger;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.KeyPairGenerator;
import java.security.KeyStore;
import java.security.Signature;
import java.security.interfaces.RSAPublicKey;
import java.security.spec.RSAKeyGenParameterSpec;

/**
 * Minimal ADB host client for the watch's own legacy wireless-adb endpoint.
 * Commands execute as Android's adb shell user, not as root.
 */
public final class AdbShellClient {
    public interface ProgressListener {
        void onWaitingForAuthorization();
    }

    private static final int CMD_CNXN = 0x4e584e43;
    private static final int CMD_AUTH = 0x48545541;
    private static final int CMD_OPEN = 0x4e45504f;
    private static final int CMD_OKAY = 0x59414b4f;
    private static final int CMD_WRTE = 0x45545257;
    private static final int CMD_CLSE = 0x45534c43;
    private static final int AUTH_TOKEN = 1;
    private static final int AUTH_SIGNATURE = 2;
    private static final int AUTH_PUBLIC_KEY = 3;
    private static final int ADB_VERSION = 0x01000001;
    private static final int MAX_DATA = 4096;
    private static final int MAX_PACKET = 1024 * 1024;
    private static final int MAX_OUTPUT = 64 * 1024;
    private static final String KEY_ALIAS = "deepseekwear-adb-host";

    private volatile Socket activeSocket;

    public synchronized String execute(String command, ProgressListener listener) throws IOException {
        if (command == null || command.trim().isEmpty()) {
            throw new IOException("ADB 命令不能为空");
        }
        if (command.length() > 4096) {
            throw new IOException("ADB 命令超过 4096 个字符");
        }

        Socket socket = new Socket();
        activeSocket = socket;
        try {
            socket.connect(new InetSocketAddress("127.0.0.1", 5555), 3000);
            socket.setSoTimeout(60000);
            InputStream in = socket.getInputStream();
            OutputStream out = socket.getOutputStream();
            KeyStore.PrivateKeyEntry key = loadOrCreateKey();
            byte[] publicKey = adbPublicKey((RSAPublicKey) key.getCertificate().getPublicKey());

            sendPacket(out, CMD_CNXN, ADB_VERSION, MAX_DATA,
                    "host::features=shell_v2,cmd\0".getBytes(StandardCharsets.UTF_8));
            authenticate(in, out, key, publicKey, listener);

            int localId = 1;
            byte[] service = ("shell:" + command + "\0").getBytes(StandardCharsets.UTF_8);
            sendPacket(out, CMD_OPEN, localId, 0, service);

            int remoteId = -1;
            ByteArrayOutputStream result = new ByteArrayOutputStream();
            boolean truncated = false;
            while (true) {
                Packet packet = readPacket(in);
                if (packet.command == CMD_OKAY && packet.arg1 == localId) {
                    remoteId = packet.arg0;
                } else if (packet.command == CMD_WRTE && packet.arg1 == localId) {
                    if (remoteId < 0) remoteId = packet.arg0;
                    int remaining = MAX_OUTPUT - result.size();
                    if (remaining > 0) {
                        int count = Math.min(remaining, packet.data.length);
                        result.write(packet.data, 0, count);
                        truncated |= count < packet.data.length;
                    } else if (packet.data.length > 0) {
                        truncated = true;
                    }
                    sendPacket(out, CMD_OKAY, localId, packet.arg0, new byte[0]);
                } else if (packet.command == CMD_CLSE && packet.arg1 == localId) {
                    if (remoteId < 0) remoteId = packet.arg0;
                    sendPacket(out, CMD_CLSE, localId, packet.arg0, new byte[0]);
                    break;
                } else if (packet.command == CMD_AUTH) {
                    throw new IOException("ADB 认证状态异常，请重新开启无线调试并授权");
                }
            }
            String text = new String(result.toByteArray(), StandardCharsets.UTF_8);
            if (truncated) text += "\n…（输出已截断）";
            return text.trim();
        } catch (IOException e) {
            if (e instanceof java.net.ConnectException) {
                throw new IOException("无法连接本机 ADB（127.0.0.1:5555）。请确认手表已开启“通过 Wi-Fi 调试”", e);
            }
            if (e instanceof java.net.SocketTimeoutException) {
                throw new IOException("ADB 等待超时；首次连接时请在系统弹窗中授权此设备", e);
            }
            throw e;
        } catch (GeneralSecurityException e) {
            throw new IOException("无法创建或读取 ADB 主机密钥：" + e.getMessage(), e);
        } finally {
            if (activeSocket == socket) activeSocket = null;
            try {
                socket.close();
            } catch (IOException ignored) {
            }
        }
    }

    public void cancel() {
        Socket socket = activeSocket;
        if (socket != null) {
            try {
                socket.close();
            } catch (IOException ignored) {
            }
        }
    }

    private void authenticate(InputStream in, OutputStream out,
                              KeyStore.PrivateKeyEntry key, byte[] publicKey,
                              ProgressListener listener)
            throws IOException, GeneralSecurityException {
        boolean signatureSent = false;
        boolean publicKeySent = false;
        for (int attempts = 0; attempts < 4; attempts++) {
            Packet packet = readPacket(in);
            if (packet.command == CMD_CNXN) return;
            if (packet.command != CMD_AUTH || packet.arg0 != AUTH_TOKEN) {
                throw new IOException("ADB 握手失败（命令 " + packet.command + "）");
            }
            if (!signatureSent) {
                Signature signature = Signature.getInstance("SHA1withRSA");
                signature.initSign(key.getPrivateKey());
                signature.update(packet.data);
                sendPacket(out, CMD_AUTH, AUTH_SIGNATURE, 0, signature.sign());
                signatureSent = true;
            } else if (!publicKeySent) {
                if (listener != null) listener.onWaitingForAuthorization();
                sendPacket(out, CMD_AUTH, AUTH_PUBLIC_KEY, 0, publicKey);
                publicKeySent = true;
            } else {
                throw new IOException("ADB 主机密钥未获授权，请确认系统授权提示");
            }
        }
        throw new IOException("ADB 握手超过重试次数");
    }

    private KeyStore.PrivateKeyEntry loadOrCreateKey() throws GeneralSecurityException, IOException {
        KeyStore store = KeyStore.getInstance("AndroidKeyStore");
        store.load(null);
        if (!store.containsAlias(KEY_ALIAS)) {
            KeyPairGenerator generator = KeyPairGenerator.getInstance(
                    KeyProperties.KEY_ALGORITHM_RSA, "AndroidKeyStore");
            generator.initialize(new KeyGenParameterSpec.Builder(KEY_ALIAS, KeyProperties.PURPOSE_SIGN)
                    .setAlgorithmParameterSpec(new RSAKeyGenParameterSpec(
                            2048, RSAKeyGenParameterSpec.F4))
                    .setDigests(KeyProperties.DIGEST_SHA1, KeyProperties.DIGEST_SHA256)
                    .setSignaturePaddings(KeyProperties.SIGNATURE_PADDING_RSA_PKCS1)
                    .build());
            generator.generateKeyPair();
        }
        KeyStore.Entry entry = store.getEntry(KEY_ALIAS, null);
        if (!(entry instanceof KeyStore.PrivateKeyEntry)) {
            throw new IOException("Android Keystore 中没有可用的 ADB 主机密钥");
        }
        return (KeyStore.PrivateKeyEntry) entry;
    }

    private static byte[] adbPublicKey(RSAPublicKey publicKey) throws IOException {
        BigInteger modulus = publicKey.getModulus();
        if (modulus.bitLength() != 2048) {
            throw new IOException("ADB 主机密钥必须是 2048 位 RSA");
        }
        BigInteger rr = BigInteger.ONE.shiftLeft(4096).mod(modulus);
        BigInteger inverseBase = BigInteger.ONE.shiftLeft(32);
        int n0inv = -modulus.modInverse(inverseBase).intValue();
        byte[] out = new byte[4 + 4 + 256 + 256 + 4];
        int offset = 0;
        putIntLe(out, offset, 64);
        offset += 4;
        putIntLe(out, offset, n0inv);
        offset += 4;
        copyLittleEndian(modulus, out, offset, 256);
        offset += 256;
        copyLittleEndian(rr, out, offset, 256);
        offset += 256;
        putIntLe(out, offset, publicKey.getPublicExponent().intValue());
        String encoded = Base64.encodeToString(out, Base64.NO_WRAP)
                + " deepseekwear@watch";
        return (encoded + "\0").getBytes(StandardCharsets.UTF_8);
    }

    private static void copyLittleEndian(BigInteger value, byte[] target, int offset, int size) {
        byte[] bigEndian = value.toByteArray();
        int start = bigEndian.length > size ? bigEndian.length - size : 0;
        int length = bigEndian.length - start;
        for (int i = 0; i < length; i++) {
            target[offset + i] = bigEndian[bigEndian.length - 1 - i];
        }
    }

    private static void sendPacket(OutputStream out, int command, int arg0, int arg1, byte[] data)
            throws IOException {
        byte[] header = new byte[24];
        putIntLe(header, 0, command);
        putIntLe(header, 4, arg0);
        putIntLe(header, 8, arg1);
        putIntLe(header, 12, data.length);
        putIntLe(header, 16, checksum(data));
        putIntLe(header, 20, command ^ 0xffffffff);
        out.write(header);
        if (data.length > 0) out.write(data);
        out.flush();
    }

    private static Packet readPacket(InputStream in) throws IOException {
        byte[] header = new byte[24];
        readFully(in, header);
        int command = getIntLe(header, 0);
        int arg0 = getIntLe(header, 4);
        int arg1 = getIntLe(header, 8);
        int length = getIntLe(header, 12);
        int expectedChecksum = getIntLe(header, 16);
        int magic = getIntLe(header, 20);
        if (magic != (command ^ 0xffffffff)) throw new IOException("ADB 数据包头校验失败");
        if (length < 0 || length > MAX_PACKET) throw new IOException("ADB 数据包长度无效");
        byte[] data = new byte[length];
        readFully(in, data);
        // Android 9 起 adbd 不再发送 checksum（该字段恒为 0），仅在对方给了非零值时校验，
        // 既兼容旧固件又不误判新设备。
        if (expectedChecksum != 0 && checksum(data) != expectedChecksum) {
            throw new IOException("ADB 数据包校验失败");
        }
        return new Packet(command, arg0, arg1, data);
    }

    private static void readFully(InputStream in, byte[] data) throws IOException {
        int offset = 0;
        while (offset < data.length) {
            int count = in.read(data, offset, data.length - offset);
            if (count < 0) throw new EOFException("ADB 连接已关闭");
            offset += count;
        }
    }

    private static int checksum(byte[] data) {
        int sum = 0;
        for (byte value : data) sum += value & 0xff;
        return sum;
    }

    private static void putIntLe(byte[] data, int offset, int value) {
        data[offset] = (byte) value;
        data[offset + 1] = (byte) (value >>> 8);
        data[offset + 2] = (byte) (value >>> 16);
        data[offset + 3] = (byte) (value >>> 24);
    }

    private static int getIntLe(byte[] data, int offset) {
        return (data[offset] & 0xff)
                | ((data[offset + 1] & 0xff) << 8)
                | ((data[offset + 2] & 0xff) << 16)
                | ((data[offset + 3] & 0xff) << 24);
    }

    private static final class Packet {
        final int command;
        final int arg0;
        final int arg1;
        final byte[] data;

        Packet(int command, int arg0, int arg1, byte[] data) {
            this.command = command;
            this.arg0 = arg0;
            this.arg1 = arg1;
            this.data = data;
        }
    }
}
