package com.gh4a.utils;

import android.os.Build;
import android.util.Base64;

import org.json.JSONException;
import org.json.JSONObject;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;

import javax.crypto.Cipher;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.PBEKeySpec;
import javax.crypto.spec.SecretKeySpec;

public final class OAuthBackupCrypto {
    private static final int ITERATIONS = 600_000;
    private static final int SALT_BYTES = 16;
    private static final int IV_BYTES = 12;
    private static final int KEY_BITS = 256;
    private static final int TAG_BITS = 128;

    private OAuthBackupCrypto() {
    }

    public static JSONObject encrypt(JSONObject payload, char[] password)
            throws GeneralSecurityException, JSONException {
        String kdf = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
                ? "PBKDF2WithHmacSHA256" : "PBKDF2WithHmacSHA1";
        SecureRandom random = new SecureRandom();
        byte[] salt = new byte[SALT_BYTES];
        random.nextBytes(salt);
        byte[] iv = new byte[IV_BYTES];
        random.nextBytes(iv);

        SecretKeySpec key = deriveKey(kdf, password, salt, ITERATIONS);
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.ENCRYPT_MODE, key, new GCMParameterSpec(TAG_BITS, iv));
        byte[] ciphertext = cipher.doFinal(payload.toString().getBytes(StandardCharsets.UTF_8));

        JSONObject wrapper = new JSONObject();
        wrapper.put("encrypted", true);
        wrapper.put("kdf", kdf);
        wrapper.put("iterations", ITERATIONS);
        wrapper.put("salt", Base64.encodeToString(salt, Base64.NO_WRAP));
        wrapper.put("iv", Base64.encodeToString(iv, Base64.NO_WRAP));
        wrapper.put("data", Base64.encodeToString(ciphertext, Base64.NO_WRAP));
        return wrapper;
    }

    public static boolean isEncrypted(JSONObject json) {
        return json.optBoolean("encrypted", false)
                && json.has("salt") && json.has("iv") && json.has("data");
    }

    public static JSONObject decrypt(JSONObject wrapper, char[] password)
            throws GeneralSecurityException, JSONException {
        String kdf = wrapper.optString("kdf", "PBKDF2WithHmacSHA256");
        int iterations = wrapper.optInt("iterations", ITERATIONS);
        byte[] salt = Base64.decode(wrapper.getString("salt"), Base64.DEFAULT);
        byte[] iv = Base64.decode(wrapper.getString("iv"), Base64.DEFAULT);
        byte[] ciphertext = Base64.decode(wrapper.getString("data"), Base64.DEFAULT);

        SecretKeySpec key = deriveKey(kdf, password, salt, iterations);
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.DECRYPT_MODE, key, new GCMParameterSpec(TAG_BITS, iv));
        byte[] plain = cipher.doFinal(ciphertext);
        return new JSONObject(new String(plain, StandardCharsets.UTF_8));
    }

    private static SecretKeySpec deriveKey(String kdf, char[] password, byte[] salt, int iterations)
            throws GeneralSecurityException {
        PBEKeySpec spec = new PBEKeySpec(password, salt, iterations, KEY_BITS);
        try {
            SecretKeyFactory factory = SecretKeyFactory.getInstance(kdf);
            return new SecretKeySpec(factory.generateSecret(spec).getEncoded(), "AES");
        } finally {
            spec.clearPassword();
        }
    }
}
