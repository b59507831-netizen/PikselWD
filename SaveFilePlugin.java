package com.worldedit.aracikutusu3;

import android.content.ContentValues;
import android.content.Context;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.provider.MediaStore;
import android.util.Base64;

import com.getcapacitor.JSObject;
import com.getcapacitor.Plugin;
import com.getcapacitor.PluginCall;
import com.getcapacitor.PluginMethod;
import com.getcapacitor.annotation.CapacitorPlugin;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Dosyayi Indirilenler klasorune parca parca yazar.
 * Adlandirma: "WD komutu.txt", "WD komutu(1).txt", "WD komutu(2).txt" ...
 */
@CapacitorPlugin(name = "SaveFile")
public class SaveFilePlugin extends Plugin {

    private final Map<String, OutputStream> streams = new HashMap<>();
    private final Map<String, String> finalNames = new HashMap<>();

    private boolean exists(String name) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            Cursor c = null;
            try {
                c = getContext().getContentResolver().query(
                        MediaStore.Downloads.EXTERNAL_CONTENT_URI,
                        new String[]{MediaStore.MediaColumns._ID},
                        MediaStore.MediaColumns.DISPLAY_NAME + "=?",
                        new String[]{name}, null);
                return c != null && c.moveToFirst();
            } catch (Exception e) {
                return false;
            } finally {
                if (c != null) c.close();
            }
        } else {
            File dir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS);
            return new File(dir, name).exists();
        }
    }

    private String freeName(String name) {
        int dot = name.lastIndexOf('.');
        String base = dot > 0 ? name.substring(0, dot) : name;
        String ext = dot > 0 ? name.substring(dot) : "";
        SharedPreferences sp = getContext().getSharedPreferences("wd_names", Context.MODE_PRIVATE);
        String key = "n_" + name;
        int n = sp.getInt(key, 0);
        String cand;
        while (true) {
            cand = (n == 0) ? name : base + "(" + n + ")" + ext;
            if (!exists(cand)) break;
            n++;
        }
        sp.edit().putInt(key, n + 1).apply();
        return cand;
    }

    @PluginMethod
    public void begin(PluginCall call) {
        String name = call.getString("name");
        String mime = call.getString("mime", "application/octet-stream");
        if (name == null || name.isEmpty()) {
            call.reject("name eksik");
            return;
        }
        try {
            String finalName = freeName(name);
            OutputStream os;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                ContentValues v = new ContentValues();
                v.put(MediaStore.MediaColumns.DISPLAY_NAME, finalName);
                v.put(MediaStore.MediaColumns.MIME_TYPE, mime);
                v.put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS);
                Uri uri = getContext().getContentResolver().insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, v);
                if (uri == null) throw new IOException("Dosya olusturulamadi");
                os = getContext().getContentResolver().openOutputStream(uri);
                if (os == null) throw new IOException("Dosya acilamadi");
            } else {
                File dir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS);
                if (!dir.exists()) dir.mkdirs();
                os = new FileOutputStream(new File(dir, finalName));
            }
            String id = UUID.randomUUID().toString();
            streams.put(id, os);
            finalNames.put(id, finalName);
            JSObject r = new JSObject();
            r.put("id", id);
            r.put("name", finalName);
            call.resolve(r);
        } catch (Exception e) {
            call.reject(e.getMessage() == null ? "Kaydetme hatasi" : e.getMessage());
        }
    }

    @PluginMethod
    public void write(PluginCall call) {
        String id = call.getString("id");
        String data = call.getString("data");
        OutputStream os = id == null ? null : streams.get(id);
        if (os == null || data == null) {
            call.reject("gecersiz istek");
            return;
        }
        try {
            os.write(Base64.decode(data, Base64.DEFAULT));
            call.resolve();
        } catch (Exception e) {
            call.reject(e.getMessage() == null ? "Yazma hatasi" : e.getMessage());
        }
    }

    @PluginMethod
    public void finish(PluginCall call) {
        String id = call.getString("id");
        OutputStream os = id == null ? null : streams.remove(id);
        String name = id == null ? null : finalNames.remove(id);
        if (os == null) {
            call.reject("gecersiz istek");
            return;
        }
        try {
            os.flush();
            os.close();
            JSObject r = new JSObject();
            r.put("name", name);
            call.resolve(r);
        } catch (Exception e) {
            call.reject(e.getMessage() == null ? "Kapatma hatasi" : e.getMessage());
        }
    }
}
