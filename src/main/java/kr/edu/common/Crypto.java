package kr.edu.common;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.HexFormat;
import javax.crypto.Cipher;
import javax.crypto.Mac;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Component
public class Crypto {
    private static final SecureRandom RANDOM = new SecureRandom();
    private final SecretKeySpec dataKey;
    private final SecretKeySpec lookupKey;

    public Crypto(@Value("${edu.security.data-key:}") String dataKey,
           @Value("${edu.security.lookup-key:}") String lookupKey) {
        byte[] data = decodeKey(dataKey);
        byte[] lookup = decodeKey(lookupKey);
        if (java.security.MessageDigest.isEqual(data, lookup)) {
            throw new IllegalArgumentException("개인정보 암호화 키와 조회 키가 서로 달라야 합니다.");
        }
        this.dataKey = new SecretKeySpec(data, "AES");
        this.lookupKey = new SecretKeySpec(lookup, "HmacSHA256");
    }

    public static byte[] decodeKey(String setting) {
        try {
            byte[] key = Base64.getDecoder().decode(setting);
            if (key.length == 32) {
                return key;
            }
        } catch (IllegalArgumentException ignored) { }
        throw new IllegalArgumentException("설정 파일의 Base64 32바이트 키를 확인하세요.");
    }

    public String encrypt(String field, String value) {
        return Base64.getEncoder().encodeToString(seal(field, value.getBytes(StandardCharsets.UTF_8)));
    }

    public String decrypt(String field, String value) {
        if (value == null) {
            return "";
        }
        return new String(open(field, Base64.getDecoder().decode(value)), StandardCharsets.UTF_8);
    }

    public byte[] seal(String field, byte[] value) {
        byte[] iv = new byte[12];
        RANDOM.nextBytes(iv);
        try {
            byte[] encrypted = cipher(Cipher.ENCRYPT_MODE, field, iv).doFinal(value);
            return ByteBuffer.allocate(1 + iv.length + encrypted.length).put((byte) 1).put(iv).put(encrypted).array();
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("개인정보 저장 실패", e);
        }
    }

    public byte[] open(String field, byte[] value) {
        try {
            ByteBuffer buffer = ByteBuffer.wrap(value);
            if (buffer.remaining() < 29 || buffer.get() != 1) {
                throw new GeneralSecurityException("Invalid encrypted data format");
            }
            byte[] iv = new byte[12];
            buffer.get(iv);
            return cipher(Cipher.DECRYPT_MODE, field, iv).doFinal(value, 13, value.length - 13);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("개인정보 읽기 실패", e);
        }
    }

    public String lookup(String field, String value) {
        return HexFormat.of().formatHex(mac(lookupKey, (field + "\n" + value).getBytes(StandardCharsets.UTF_8)));
    }

    public static byte[] mac(SecretKeySpec key, byte[] bytes) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(key);
            return mac.doFinal(bytes);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }

    public static String pin() {
        return "%06d".formatted(RANDOM.nextInt(1_000_000));
    }

    public static String randomPassword() {
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    private Cipher cipher(int mode, String field, byte[] iv) throws GeneralSecurityException {
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(mode, dataKey, new GCMParameterSpec(128, iv));
        cipher.updateAAD(field.getBytes(StandardCharsets.UTF_8));
        return cipher;
    }
}
