package net.kdt.pojavlaunch.yggdrasil;

import android.app.Dialog;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Rect;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import net.kdt.pojavlaunch.Tools;
import net.kdt.pojavlaunch.value.MinecraftAccount;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;

/**
 * Clean, self-contained Offline Skin & Cape Studio dialog for Morphyz Launcher.
 * Configures custom 64x64 / 64x32 PNG skins, slim (Alex) / classic (Steve) arms,
 * and PNG capes served locally via {@link LocalYggdrasilServer} + authlib-injector.
 */
public final class OfflineSkinStudioDialog {

    public interface ImagePickerRequester {
        void pickPng(boolean isCape, @NonNull UriCallback callback);
    }

    public interface UriCallback {
        void onPicked(@Nullable Uri uri);
    }

    private OfflineSkinStudioDialog() {}

    public static void show(@NonNull Context ctx,
                            @Nullable MinecraftAccount account,
                            @NonNull ImagePickerRequester picker,
                            @Nullable Runnable onAccountUpdated) {
        if (account == null) {
            Toast.makeText(ctx, "Create or select an account first.", Toast.LENGTH_SHORT).show();
            return;
        }
        if (!account.isLocal()) {
            Toast.makeText(ctx, "Custom offline skins apply to Local / Offline accounts.", Toast.LENGTH_LONG).show();
            return;
        }

        Dialog dialog = new Dialog(ctx);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);

        LinearLayout root = new LinearLayout(ctx);
        root.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Color.parseColor("#121216"));
        bg.setCornerRadius(dp(ctx, 14));
        bg.setStroke(dp(ctx, 1), Color.parseColor("#44FF7A00"));
        root.setBackground(bg);
        int pad = dp(ctx, 16);
        root.setPadding(pad, pad, pad, pad);

        // Header
        TextView title = new TextView(ctx);
        title.setText("Offline Skins & Capes • " + account.username);
        title.setTextColor(Color.WHITE);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        root.addView(title);

        TextView sub = new TextView(ctx);
        sub.setText("Powered by Morphyz localhost Yggdrasil bridge (100% offline, zero external servers).");
        sub.setTextColor(Color.parseColor("#AAAAAF"));
        sub.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        sub.setPadding(0, dp(ctx, 2), 0, dp(ctx, 12));
        root.addView(sub);

        // Preview row
        LinearLayout previewRow = new LinearLayout(ctx);
        previewRow.setOrientation(LinearLayout.HORIZONTAL);
        previewRow.setGravity(Gravity.CENTER_VERTICAL);
        GradientDrawable cardBg = new GradientDrawable();
        cardBg.setColor(Color.parseColor("#1B1B22"));
        cardBg.setCornerRadius(dp(ctx, 10));
        previewRow.setBackground(cardBg);
        int cPad = dp(ctx, 12);
        previewRow.setPadding(cPad, cPad, cPad, cPad);

        ImageView skinPreview = new ImageView(ctx);
        skinPreview.setScaleType(ImageView.ScaleType.FIT_CENTER);
        LinearLayout.LayoutParams imgLp = new LinearLayout.LayoutParams(dp(ctx, 72), dp(ctx, 72));
        imgLp.rightMargin = dp(ctx, 14);
        previewRow.addView(skinPreview, imgLp);

        LinearLayout statusCol = new LinearLayout(ctx);
        statusCol.setOrientation(LinearLayout.VERTICAL);
        TextView skinStatus = new TextView(ctx);
        skinStatus.setTextColor(Color.WHITE);
        skinStatus.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        skinStatus.setTypeface(Typeface.DEFAULT_BOLD);
        statusCol.addView(skinStatus);

        TextView capeStatus = new TextView(ctx);
        capeStatus.setTextColor(Color.parseColor("#BBBBCC"));
        capeStatus.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        capeStatus.setPadding(0, dp(ctx, 4), 0, dp(ctx, 6));
        statusCol.addView(capeStatus);

        Switch slimSwitch = new Switch(ctx);
        slimSwitch.setText("Slim arms (Alex 3px model)");
        slimSwitch.setTextColor(Color.parseColor("#E0E0E8"));
        slimSwitch.setChecked(account.isSlimSkin);
        slimSwitch.setOnCheckedChangeListener((btn, checked) -> {
            account.isSlimSkin = checked;
            saveAccountQuietly(account, onAccountUpdated);
        });
        statusCol.addView(slimSwitch);

        previewRow.addView(statusCol, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        root.addView(previewRow);

        Runnable refreshUi = () -> {
            boolean hasSkin = !TextUtils.isEmpty(account.customSkinPath) && new File(account.customSkinPath).isFile();
            boolean hasCape = !TextUtils.isEmpty(account.customCapePath) && new File(account.customCapePath).isFile();
            skinStatus.setText(hasSkin ? "Skin: Custom PNG active" : "Skin: Default (Steve / Alex)");
            capeStatus.setText(hasCape ? "Cape: Custom PNG active" : "Cape: None");
            Bitmap preview = renderBodyPreview(account.customSkinPath);
            if (preview != null) {
                skinPreview.setImageBitmap(preview);
            } else {
                skinPreview.setImageResource(net.kdt.pojavlaunch.R.drawable.ic_morphyz_logo);
            }
        };
        refreshUi.run();

        // Buttons row 1: Skin & Cape import
        LinearLayout row1 = new LinearLayout(ctx);
        row1.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams row1Lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        row1Lp.topMargin = dp(ctx, 12);

        Button pickSkinBtn = makeBtn(ctx, "Import Skin PNG", "#FF6B00", Color.WHITE);
        pickSkinBtn.setOnClickListener(v -> picker.pickPng(false, uri -> {
            if (uri == null) return;
            File saved = copyAndValidate(ctx, uri, account.username, false);
            if (saved != null) {
                PlayerSkin analyzed = readAnalyzedSkin(saved);
                account.customSkinPath = saved.getAbsolutePath();
                if (analyzed != null) {
                    account.isSlimSkin = (analyzed.getModel() == SkinModelType.ALEX);
                    slimSwitch.setChecked(account.isSlimSkin);
                }
                account.clearFaceCache();
                saveAccountQuietly(account, onAccountUpdated);
                refreshUi.run();
                Toast.makeText(ctx, "Skin applied for " + account.username, Toast.LENGTH_SHORT).show();
            }
        }));

        Button pickCapeBtn = makeBtn(ctx, "Import Cape PNG", "#282832", Color.WHITE);
        pickCapeBtn.setOnClickListener(v -> picker.pickPng(true, uri -> {
            if (uri == null) return;
            File saved = copyAndValidate(ctx, uri, account.username, true);
            if (saved != null) {
                account.customCapePath = saved.getAbsolutePath();
                saveAccountQuietly(account, onAccountUpdated);
                refreshUi.run();
                Toast.makeText(ctx, "Cape applied for " + account.username, Toast.LENGTH_SHORT).show();
            }
        }));

        LinearLayout.LayoutParams half1 = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        half1.rightMargin = dp(ctx, 6);
        LinearLayout.LayoutParams half2 = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        half2.leftMargin = dp(ctx, 6);
        row1.addView(pickSkinBtn, half1);
        row1.addView(pickCapeBtn, half2);
        root.addView(row1, row1Lp);

        // Buttons row 2: Reset & Done
        LinearLayout row2 = new LinearLayout(ctx);
        row2.setOrientation(LinearLayout.HORIZONTAL);
        row2.setGravity(Gravity.END);
        LinearLayout.LayoutParams row2Lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        row2Lp.topMargin = dp(ctx, 10);

        Button clearBtn = makeBtn(ctx, "Reset to Default", "#22222A", Color.parseColor("#FF8A80"));
        clearBtn.setOnClickListener(v -> {
            account.customSkinPath = null;
            account.customCapePath = null;
            account.isSlimSkin = false;
            slimSwitch.setChecked(false);
            account.clearFaceCache();
            saveAccountQuietly(account, onAccountUpdated);
            refreshUi.run();
            Toast.makeText(ctx, "Cleared custom skin & cape", Toast.LENGTH_SHORT).show();
        });

        Button doneBtn = makeBtn(ctx, "Done", "#282832", Color.WHITE);
        doneBtn.setOnClickListener(v -> dialog.dismiss());

        LinearLayout.LayoutParams gap = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        gap.leftMargin = dp(ctx, 8);
        row2.addView(clearBtn);
        row2.addView(doneBtn, gap);
        root.addView(row2, row2Lp);

        dialog.setContentView(root);
        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawableResource(android.R.color.transparent);
            int w = Math.min(dp(ctx, 480), (int) (ctx.getResources().getDisplayMetrics().widthPixels * 0.92f));
            dialog.getWindow().setLayout(w, ViewGroup.LayoutParams.WRAP_CONTENT);
        }
        dialog.show();
    }

    private static File copyAndValidate(Context ctx, Uri uri, String username, boolean isCape) {
        try {
            File dir = new File(Tools.DIR_DATA, "offline_cosmetics");
            if (!dir.exists() && !dir.mkdirs()) {
                // ignore
            }
            String safeUser = username.replaceAll("[^a-zA-Z0-9_.-]", "_");
            File dest = new File(dir, safeUser + (isCape ? "_cape.png" : "_skin.png"));
            try (InputStream in = ctx.getContentResolver().openInputStream(uri);
                 FileOutputStream out = new FileOutputStream(dest)) {
                if (in == null) return null;
                byte[] buf = new byte[8192];
                int n;
                while ((n = in.read(buf)) > 0) {
                    out.write(buf, 0, n);
                }
            }
            Bitmap bmp = BitmapFactory.decodeFile(dest.getAbsolutePath());
            if (bmp == null) {
                //noinspection ResultOfMethodCallIgnored
                dest.delete();
                Toast.makeText(ctx, "Selected file is not a valid PNG image.", Toast.LENGTH_LONG).show();
                return null;
            }
            int w = bmp.getWidth();
            int h = bmp.getHeight();
            bmp.recycle();
            if (!isCape && !((w == 64 && h == 64) || (w == 64 && h == 32))) {
                //noinspection ResultOfMethodCallIgnored
                dest.delete();
                Toast.makeText(ctx, "Minecraft skins must be 64x64 or 64x32 PNG (got " + w + "x" + h + ").", Toast.LENGTH_LONG).show();
                return null;
            }
            return dest;
        } catch (Throwable t) {
            Toast.makeText(ctx, "Failed to import PNG: " + t.getMessage(), Toast.LENGTH_LONG).show();
            return null;
        }
    }

    private static PlayerSkin readAnalyzedSkin(File f) {
        try ( java.io.FileInputStream in = new java.io.FileInputStream(f);
              java.io.ByteArrayOutputStream bos = new java.io.ByteArrayOutputStream()) {
            byte[] buf = new byte[4096];
            int n;
            while ((n = in.read(buf)) > 0) bos.write(buf, 0, n);
            return SkinAnalyzer.prepareSkin(bos.toByteArray());
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static Bitmap renderBodyPreview(String skinPath) {
        if (TextUtils.isEmpty(skinPath)) return null;
        File f = new File(skinPath);
        if (!f.isFile()) return null;
        Bitmap raw = BitmapFactory.decodeFile(f.getAbsolutePath());
        if (raw == null || raw.getWidth() < 64 || raw.getHeight() < 32) {
            if (raw != null) raw.recycle();
            return null;
        }
        // Render 16x32 front-facing Minecraft character preview (head + torso + arms + legs)
        Bitmap canvasBmp = Bitmap.createBitmap(16, 32, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(canvasBmp);
        // Head + hat
        c.drawBitmap(raw, new Rect(8, 8, 16, 16), new Rect(4, 0, 12, 8), null);
        c.drawBitmap(raw, new Rect(40, 8, 48, 16), new Rect(4, 0, 12, 8), null);
        // Body
        c.drawBitmap(raw, new Rect(20, 20, 28, 32), new Rect(4, 8, 12, 20), null);
        // Right arm (viewer left)
        c.drawBitmap(raw, new Rect(44, 20, 48, 32), new Rect(0, 8, 4, 20), null);
        // Left arm (viewer right)
        if (raw.getHeight() >= 64) {
            c.drawBitmap(raw, new Rect(36, 52, 40, 64), new Rect(12, 8, 16, 20), null);
        } else {
            c.drawBitmap(raw, new Rect(44, 20, 48, 32), new Rect(12, 8, 16, 20), null);
        }
        // Right leg (viewer left)
        c.drawBitmap(raw, new Rect(4, 20, 8, 32), new Rect(4, 20, 8, 32), null);
        // Left leg (viewer right)
        if (raw.getHeight() >= 64) {
            c.drawBitmap(raw, new Rect(20, 52, 24, 64), new Rect(8, 20, 12, 32), null);
        } else {
            c.drawBitmap(raw, new Rect(4, 20, 8, 32), new Rect(8, 20, 12, 32), null);
        }
        Bitmap scaled = Bitmap.createScaledBitmap(canvasBmp, 96, 192, false);
        canvasBmp.recycle();
        raw.recycle();
        return scaled;
    }

    private static void saveAccountQuietly(MinecraftAccount acc, @Nullable Runnable cb) {
        try {
            acc.save();
            if (cb != null) cb.run();
        } catch (Throwable ignored) {}
    }

    private static Button makeBtn(Context ctx, String label, String hexBg, int textColor) {
        Button b = new Button(ctx);
        b.setText(label);
        b.setAllCaps(false);
        b.setTextColor(textColor);
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Color.parseColor(hexBg));
        bg.setCornerRadius(dp(ctx, 8));
        b.setBackground(bg);
        b.setPadding(dp(ctx, 12), dp(ctx, 9), dp(ctx, 12), dp(ctx, 9));
        return b;
    }

    private static int dp(Context ctx, int v) {
        return Math.round(v * ctx.getResources().getDisplayMetrics().density);
    }
}
