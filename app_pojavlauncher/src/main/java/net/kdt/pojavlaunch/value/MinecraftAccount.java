package net.kdt.pojavlaunch.value;


import android.graphics.BitmapFactory;
import android.util.Log;

import net.kdt.pojavlaunch.*;
import net.kdt.pojavlaunch.utils.FileUtils;

import java.io.*;
import com.google.gson.*;
import android.graphics.Bitmap;
import android.util.Base64;

import androidx.annotation.Keep;
import androidx.annotation.Nullable;

import org.apache.commons.io.IOUtils;

@SuppressWarnings("IOStreamConstructor")
@Keep
public class MinecraftAccount {
    public String accessToken = "0"; // access token
    public String clientToken = "0"; // clientID: refresh and invalidate
    public String profileId = "00000000-0000-0000-0000-000000000000"; // profile UUID, for obtaining skin
    public String username = "Steve";
    public String selectedVersion = "1.7.10";
    public boolean isMicrosoft = false;
    public String msaRefreshToken = "0";
    public String xuid;
    public long expiresAt;
    public String skinFaceBase64;
    public String customSkinPath;
    public String customCapePath;
    public boolean isSlimSkin = false;
    private Bitmap mFaceCache;
    
    void updateSkinFace(String uuid) {
        try {
            File skinFile = getSkinFaceFile(username);
            Tools.downloadFile("https://mc-heads.net/head/" + uuid + "/100", skinFile.getAbsolutePath());
            
            Log.i("SkinLoader", "Update skin face success");
        } catch (IOException e) {
            // Skin refresh limit, no internet connection, etc...
            // Simply ignore updating skin face
            Log.w("SkinLoader", "Could not update skin face", e);
        }
    }

    public boolean isLocal(){
        return accessToken.equals("0") && !username.startsWith("Demo.");
    }

    public boolean isDemo(){
        return username.startsWith("Demo.");
    }
    
    public void updateSkinFace() {
        updateSkinFace(profileId);
    }
    
    public String save(String outPath) throws IOException {
        Tools.write(outPath, Tools.GLOBAL_GSON.toJson(this));
        return username;
    }
    
    public String save() throws IOException {
        return save(Tools.DIR_ACCOUNT_NEW + "/" + username + ".json");
    }
    
    public static MinecraftAccount parse(String content) throws JsonSyntaxException {
        return Tools.GLOBAL_GSON.fromJson(content, MinecraftAccount.class);
    }
    @Nullable
    public static MinecraftAccount load(String name) {
        if(!accountExists(name)) return null;
        try {
            MinecraftAccount acc = parse(Tools.read(Tools.DIR_ACCOUNT_NEW + "/" + name + ".json"));
            if (acc.accessToken == null) {
                acc.accessToken = "0";
            }
            if (acc.clientToken == null) {
                acc.clientToken = "0";
            }
            if (acc.profileId == null || "00000000-0000-0000-0000-000000000000".equals(acc.profileId)) {
                if (acc.isLocal() && acc.username != null && !acc.username.isEmpty() && !"0".equals(acc.username)) {
                    acc.profileId = java.util.UUID.nameUUIDFromBytes(
                            ("OfflinePlayer:" + acc.username).getBytes(java.nio.charset.StandardCharsets.UTF_8)).toString();
                } else if (acc.profileId == null) {
                    acc.profileId = "00000000-0000-0000-0000-000000000000";
                }
            }
            if (acc.username == null) {
                acc.username = "0";
            }
            if (acc.selectedVersion == null) {
                acc.selectedVersion = "1.7.10";
            }
            if (acc.msaRefreshToken == null) {
                acc.msaRefreshToken = "0";
            }
            return acc;
        } catch(NullPointerException | IOException | JsonSyntaxException e) {
            Log.e(MinecraftAccount.class.getName(), "Caught an exception while loading the profile",e);
            return null;
        }
    }

    public void clearFaceCache() {
        mFaceCache = null;
    }

    public Bitmap getSkinFace(){
        if (isLocal()) {
            if (customSkinPath != null && !customSkinPath.isEmpty()) {
                File f = new File(customSkinPath);
                if (f.isFile()) {
                    Bitmap raw = BitmapFactory.decodeFile(f.getAbsolutePath());
                    if (raw != null && raw.getWidth() >= 64 && raw.getHeight() >= 32) {
                        Bitmap head = Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888);
                        android.graphics.Canvas c = new android.graphics.Canvas(head);
                        c.drawBitmap(raw, new android.graphics.Rect(8, 8, 16, 16), new android.graphics.Rect(0, 0, 8, 8), null);
                        c.drawBitmap(raw, new android.graphics.Rect(40, 8, 48, 16), new android.graphics.Rect(0, 0, 8, 8), null);
                        Bitmap scaled = Bitmap.createScaledBitmap(head, 64, 64, false);
                        head.recycle();
                        raw.recycle();
                        return scaled;
                    }
                    if (raw != null) raw.recycle();
                }
            }
            return null;
        }

        File skinFaceFile = getSkinFaceFile(username);
        if (!skinFaceFile.exists()) {
            // Legacy version, storing the head inside the json as base 64
            if(skinFaceBase64 == null) return null;
            byte[] faceIconBytes = Base64.decode(skinFaceBase64, Base64.DEFAULT);
            return BitmapFactory.decodeByteArray(faceIconBytes, 0, faceIconBytes.length);
        } else {
            if(mFaceCache == null) {
                mFaceCache = BitmapFactory.decodeFile(skinFaceFile.getAbsolutePath());
            }
        }

        return mFaceCache;
    }

    public static Bitmap getSkinFace(String username) {
        return BitmapFactory.decodeFile(getSkinFaceFile(username).getAbsolutePath());
    }

    private static File getSkinFaceFile(String username) {
        return new File(Tools.DIR_CACHE, username + ".png");
    }

    private static boolean accountExists(String username){
        return new File(Tools.DIR_ACCOUNT_NEW + "/" + username + ".json").exists();
    }
}
