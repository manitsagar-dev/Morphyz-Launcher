package net.kdt.pojavlaunch.fragments;

import android.app.Dialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.Button;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;

import net.kdt.pojavlaunch.R;
import net.kdt.pojavlaunch.Tools;
import net.kdt.pojavlaunch.utils.CrashAnalyzer;

import java.io.File;
import java.io.FileInputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * In-app log & diagnostics viewer for Morphyz Launcher.
 * Lets the user inspect, copy, or share latestlog.txt, previouslog.txt,
 * latest-exit-diagnostics.txt, and latestcrash.txt without leaving the app.
 */
public final class LogViewerDialog {

    private LogViewerDialog() {}

    private static final class LogSource {
        final String label;
        final File file;

        LogSource(String label, File file) {
            this.label = label;
            this.file = file;
        }
    }

    public static void show(@NonNull Context ctx) {
        List<LogSource> sources = collectSources(ctx);
        Dialog dialog = new Dialog(ctx);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);

        LinearLayout root = new LinearLayout(ctx);
        root.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable rootBg = new GradientDrawable();
        rootBg.setColor(Color.parseColor("#111115"));
        rootBg.setCornerRadius(dp(ctx, 14));
        rootBg.setStroke(dp(ctx, 1), Color.parseColor("#33FF7A00"));
        root.setBackground(rootBg);
        int pad = dp(ctx, 14);
        root.setPadding(pad, pad, pad, pad);

        // Title bar
        LinearLayout header = new LinearLayout(ctx);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);

        TextView title = new TextView(ctx);
        title.setText("Morphyz Logs & Diagnostics");
        title.setTextColor(Color.WHITE);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        header.addView(title, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        Button closeTop = makeChipButton(ctx, "Close", "#26262E", Color.WHITE);
        closeTop.setOnClickListener(v -> dialog.dismiss());
        header.addView(closeTop);
        root.addView(header);

        // Source selector row
        HorizontalScrollView tabScroll = new HorizontalScrollView(ctx);
        tabScroll.setHorizontalScrollBarEnabled(false);
        LinearLayout tabRow = new LinearLayout(ctx);
        tabRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams tabScrollLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tabScrollLp.topMargin = dp(ctx, 8);
        tabScrollLp.bottomMargin = dp(ctx, 8);
        tabScroll.addView(tabRow);
        root.addView(tabScroll, tabScrollLp);

        // Triage banner
        TextView triageBanner = new TextView(ctx);
        triageBanner.setTextColor(Color.parseColor("#FFD2A6"));
        triageBanner.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        triageBanner.setPadding(dp(ctx, 10), dp(ctx, 6), dp(ctx, 10), dp(ctx, 6));
        GradientDrawable bannerBg = new GradientDrawable();
        bannerBg.setColor(Color.parseColor("#1C1714"));
        bannerBg.setCornerRadius(dp(ctx, 8));
        triageBanner.setBackground(bannerBg);
        LinearLayout.LayoutParams bannerLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        bannerLp.bottomMargin = dp(ctx, 8);
        root.addView(triageBanner, bannerLp);

        // Log content area
        ScrollView vScroll = new ScrollView(ctx);
        GradientDrawable codeBg = new GradientDrawable();
        codeBg.setColor(Color.parseColor("#0B0B0E"));
        codeBg.setCornerRadius(dp(ctx, 8));
        codeBg.setStroke(dp(ctx, 1), Color.parseColor("#24242C"));
        vScroll.setBackground(codeBg);
        int codePad = dp(ctx, 10);
        vScroll.setPadding(codePad, codePad, codePad, codePad);

        HorizontalScrollView hScroll = new HorizontalScrollView(ctx);
        TextView logContent = new TextView(ctx);
        logContent.setTextColor(Color.parseColor("#E6E6EE"));
        logContent.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        logContent.setTypeface(Typeface.MONOSPACE);
        logContent.setTextIsSelectable(true);
        hScroll.addView(logContent);
        vScroll.addView(hScroll);

        LinearLayout.LayoutParams scrollLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f);
        root.addView(vScroll, scrollLp);

        final String[] currentText = {""};
        final List<Button> tabButtons = new ArrayList<>();

        Runnable updateTabsVisual = () -> {};
        final int[] activeIdx = {0};

        for (int i = 0; i < sources.size(); i++) {
            final int index = i;
            LogSource src = sources.get(i);
            Button tabBtn = makeChipButton(ctx, src.label, "#1E1E24", Color.parseColor("#CCCCCC"));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.rightMargin = dp(ctx, 6);
            tabRow.addView(tabBtn, lp);
            tabButtons.add(tabBtn);

            tabBtn.setOnClickListener(v -> {
                activeIdx[0] = index;
                for (int j = 0; j < tabButtons.size(); j++) {
                    styleChip(ctx, tabButtons.get(j), j == index);
                }
                String txt = readFileTail(sources.get(index).file, 96 * 1024);
                currentText[0] = txt;
                logContent.setText(txt);
                CrashAnalyzer.Result r = CrashAnalyzer.analyse(txt, 0);
                String culprit = TextUtils.isEmpty(r.culprit) ? "" : (" • " + r.culprit);
                triageBanner.setText("Diagnostic summary: " + r.category + " — " + r.title + culprit
                        + "\nPath: " + sources.get(index).file.getAbsolutePath());
                vScroll.post(() -> vScroll.fullScroll(ScrollView.FOCUS_DOWN));
            });
        }

        // Bottom actions
        LinearLayout footer = new LinearLayout(ctx);
        footer.setOrientation(LinearLayout.HORIZONTAL);
        footer.setGravity(Gravity.END);
        LinearLayout.LayoutParams footerLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        footerLp.topMargin = dp(ctx, 10);

        Button scrollBottomBtn = makeChipButton(ctx, "Jump to End", "#22222A", Color.WHITE);
        scrollBottomBtn.setOnClickListener(v -> vScroll.fullScroll(ScrollView.FOCUS_DOWN));

        Button copyBtn = makeChipButton(ctx, "Copy Log", "#FF6B00", Color.WHITE);
        copyBtn.setOnClickListener(v -> {
            ClipboardManager mgr = (ClipboardManager) ctx.getSystemService(Context.CLIPBOARD_SERVICE);
            if (mgr != null) {
                mgr.setPrimaryClip(ClipData.newPlainText("Morphyz Log", currentText[0]));
                Toast.makeText(ctx, "Log copied to clipboard", Toast.LENGTH_SHORT).show();
            }
        });

        Button shareBtn = makeChipButton(ctx, ctx.getString(R.string.main_share_logs), "#26262E", Color.WHITE);
        shareBtn.setOnClickListener(v -> Tools.shareLog(ctx));

        LinearLayout.LayoutParams btnGap = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        btnGap.leftMargin = dp(ctx, 8);
        footer.addView(scrollBottomBtn);
        footer.addView(copyBtn, btnGap);
        LinearLayout.LayoutParams btnGap2 = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        btnGap2.leftMargin = dp(ctx, 8);
        footer.addView(shareBtn, btnGap2);
        root.addView(footer, footerLp);

        if (!tabButtons.isEmpty()) {
            tabButtons.get(0).performClick();
        }

        dialog.setContentView(root);
        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawableResource(android.R.color.transparent);
            int w = (int) (ctx.getResources().getDisplayMetrics().widthPixels * 0.94f);
            int h = (int) (ctx.getResources().getDisplayMetrics().heightPixels * 0.88f);
            dialog.getWindow().setLayout(w, h);
        }
        dialog.show();
    }

    private static List<LogSource> collectSources(Context ctx) {
        List<LogSource> list = new ArrayList<>();
        File gameHome = Tools.DIR_GAME_HOME != null ? new File(Tools.DIR_GAME_HOME) : ctx.getExternalFilesDir(null);
        if (gameHome != null) {
            list.add(new LogSource("latestlog.txt", new File(gameHome, "latestlog.txt")));
            list.add(new LogSource("previouslog.txt", new File(gameHome, "previouslog.txt")));
            list.add(new LogSource("Exit Diagnostics", new File(gameHome, "latest-exit-diagnostics.txt")));
            list.add(new LogSource("latestcrash.txt", new File(gameHome, "latestcrash.txt")));
        }
        File internalDiag = new File(ctx.getFilesDir(), "latest-exit-diagnostics.txt");
        if (internalDiag.isFile() && (gameHome == null || !new File(gameHome, "latest-exit-diagnostics.txt").isFile())) {
            list.add(new LogSource("Exit Diagnostics (internal)", internalDiag));
        }
        return list;
    }

    private static String readFileTail(File file, int maxBytes) {
        if (file == null || !file.isFile()) {
            return "<File not created yet: " + (file != null ? file.getName() : "unknown") + ">";
        }
        long length = file.length();
        if (length == 0) {
            return "<Empty file: " + file.getName() + ">";
        }
        try (FileInputStream in = new FileInputStream(file)) {
            boolean truncated = length > maxBytes;
            if (truncated) {
                //noinspection ResultOfMethodCallIgnored
                in.skip(length - maxBytes);
            }
            byte[] buf = new byte[(int) Math.min(length, maxBytes)];
            int read = in.read(buf);
            if (read <= 0) return "<Empty>";
            String body = new String(buf, 0, read, StandardCharsets.UTF_8);
            return truncated
                    ? "[Showing last " + (maxBytes / 1024) + " KB of " + (length / 1024) + " KB]\n\n" + body
                    : body;
        } catch (Throwable t) {
            return "<Failed to read " + file.getName() + ": " + t.getMessage() + ">";
        }
    }

    private static Button makeChipButton(Context ctx, String text, String hexBg, int textColor) {
        Button b = new Button(ctx);
        b.setText(text);
        b.setAllCaps(false);
        b.setTextColor(textColor);
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        b.setMinimumHeight(0);
        b.setMinimumWidth(0);
        b.setMinHeight(0);
        b.setMinWidth(0);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Color.parseColor(hexBg));
        bg.setCornerRadius(dp(ctx, 8));
        b.setBackground(bg);
        b.setPadding(dp(ctx, 12), dp(ctx, 7), dp(ctx, 12), dp(ctx, 7));
        return b;
    }

    private static void styleChip(Context ctx, Button b, boolean selected) {
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Color.parseColor(selected ? "#FF6B00" : "#1E1E24"));
        bg.setCornerRadius(dp(ctx, 8));
        b.setBackground(bg);
        b.setTextColor(selected ? Color.WHITE : Color.parseColor("#CCCCCC"));
    }

    private static int dp(Context ctx, int v) {
        return Math.round(v * ctx.getResources().getDisplayMetrics().density);
    }
}
