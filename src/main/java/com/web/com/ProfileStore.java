package com.web.com;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.Base64;

import org.json.JSONArray;
import org.json.JSONObject;

import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.List;

import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;

/**
 * 基于 SharedPreferences + AES/GCM 的本地存储。
 * 密钥本机保存。
 */
public class ProfileStore {

    private static final String PREFS = "code_server_profiles";
    private static final String KEY_PROFILES = "profiles";

    private final SharedPreferences prefs;
    private final LocalCrypto crypto;

    public ProfileStore(Context context) {
        this.prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        this.crypto = new LocalCrypto(context);
    }

    public List<Profile> list() {
        List<Profile> result = new ArrayList<>();
        String raw = prefs.getString(KEY_PROFILES, "[]");
        try {
            JSONArray arr = new JSONArray(raw);
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.getJSONObject(i);
                result.add(new Profile(
                        o.getLong("id"),
                        o.getString("name"),
                        o.getInt("port"),
                        crypto.decrypt(o.getString("pwd")),
                        o.optString("avatar", "")
                ));
            }
        } catch (Exception e) {
            // 数据损坏时回退空列表，避免启动崩
            result.clear();
        }
        return result;
    }

    public void save(Profile profile) {
        List<Profile> current = list();
        int idx = -1;
        for (int i = 0; i < current.size(); i++) {
            if (current.get(i).id == profile.id) {
                idx = i;
                break;
            }
        }
        if (idx >= 0) {
            current.set(idx, profile);
        } else {
            current.add(profile);
        }
        persist(current);
    }

    public void delete(long id) {
        List<Profile> current = list();
        List<Profile> kept = new ArrayList<>();
        for (Profile p : current) {
            if (p.id != id) kept.add(p);
        }
        persist(kept);
    }

    public long nextId() {
        long max = 0;
        for (Profile p : list()) {
            if (p.id > max) max = p.id;
        }
        return max + 1;
    }

    public Profile find(long id) {
        for (Profile p : list()) {
            if (p.id == id) return p;
        }
        return null;
    }

    private void persist(List<Profile> profiles) {
        JSONArray arr = new JSONArray();
        try {
            for (Profile p : profiles) {
                JSONObject o = new JSONObject();
                o.put("id", p.id);
                o.put("name", p.name);
                o.put("port", p.port);
                o.put("pwd", crypto.encrypt(p.password));
                o.put("avatar", p.avatar == null ? "" : p.avatar);
                arr.put(o);
            }
            prefs.edit().putString(KEY_PROFILES, arr.toString()).apply();
        } catch (Exception e) {
            // 序列化失败不落盘
        }
    }

    /** 轻量 AES/GCM 加解密，密钥从本机生成并持久化。 */
    private static class LocalCrypto {
        private static final String KEY_PREFS = "code_server_crypto";
        private static final String KEY_KEY = "key";
        private final byte[] key;

        LocalCrypto(Context context) {
            SharedPreferences sp = context.getSharedPreferences(KEY_PREFS, Context.MODE_PRIVATE);
            String existing = sp.getString(KEY_KEY, null);
            if (existing != null) {
                key = Base64.decode(existing, Base64.DEFAULT);
            } else {
                byte[] newKey = new byte[32];
                new SecureRandom().nextBytes(newKey);
                sp.edit().putString(KEY_KEY, Base64.encodeToString(newKey, Base64.DEFAULT)).apply();
                key = newKey;
            }
        }

        String encrypt(String plain) {
            if (plain == null || plain.isEmpty()) return "";
            try {
                Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
                cipher.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(key, "AES"));
                byte[] iv = cipher.getIV();
                byte[] body = cipher.doFinal(plain.getBytes("UTF-8"));
                byte[] combined = new byte[iv.length + body.length];
                System.arraycopy(iv, 0, combined, 0, iv.length);
                System.arraycopy(body, 0, combined, iv.length, body.length);
                return Base64.encodeToString(combined, Base64.NO_WRAP);
            } catch (Exception e) {
                return "";
            }
        }

        String decrypt(String encoded) {
            if (encoded == null || encoded.isEmpty()) return "";
            try {
                byte[] combined = Base64.decode(encoded, Base64.DEFAULT);
                byte[] iv = new byte[12];
                System.arraycopy(combined, 0, iv, 0, 12);
                byte[] body = new byte[combined.length - 12];
                System.arraycopy(combined, 12, body, 0, body.length);
                Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
                cipher.init(Cipher.DECRYPT_MODE, new SecretKeySpec(key, "AES"),
                        new GCMParameterSpec(128, iv));
                return new String(cipher.doFinal(body), "UTF-8");
            } catch (Exception e) {
                return "";
            }
        }
    }
}
