package net.kdt.pojavlaunch;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;

import net.kdt.pojavlaunch.utils.CrashAnalyzer;

import java.io.File;
import java.io.FileInputStream;
import java.nio.charset.StandardCharsets;

/**
 * Rich, copyable, shareable crash & exit-diagnostics screen for Morphyz Launcher.
 * Works safely inside the isolated `:error` process as well as from main-process
 * {@link net.kdt.pojavlaunch.utils.CrashDiagnostics}.
 */
public class FatalErrorActivity extends AppCompatActivity {

    private static final String EXTRA_RAW_TEXT = "rawErrorText";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        Bundle extras = getIntent().getExtras();
        if (extras == null) {
            finish();
            return;
        }
        boolean storageAllow = extras.getBoolean("storageAllow", false);
        Throwable throwable = (Throwable) extras.getSerializable("throwable");
        String rawText = extras.getString(EXTRA_RAW_TEXT);
        String strSavePath = extras.getString("savePath");

        final String primaryReport;
        if (!TextUtils.isEmpty(rawText)) {
            primaryReport = rawText;
        } else if (throwable != null) {
            primaryReport = Tools.printToString(throwable);
        } else {
            primaryReport = "<no exception details recorded>";
        }

        // Append tail of previouslog.txt / latestlog.txt if present so native kills also show the last JVM/GL lines
        String logTail = readRecentLogTail();
        final String fullReport = TextUtils.isEmpty(logTail)
                ? primaryReport
                : primaryReport + "\n\n================ RECENT GAME LOG TAIL ================\n" + logTail;

        CrashAnalyzer.Result triage = CrashAnalyzer.analyse(fullReport, 1);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Color.parseColor("#0E0E10"));
        int pad = dp(16);
        root.setPadding(pad, pad, pad, pad);

        // Header bar
        TextView badge = new TextView(this);
        badge.setText("MORPHYZ DIAGNOSTICS • " + triage.category.toUpperCase());
        badge.setTextColor(Color.parseColor("#FF7A00"));
        badge.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        badge.setTypeface(Typeface.DEFAULT_BOLD);
        root.addView(badge);

        TextView titleView = new TextView(this);
        titleView.setText(triage.title);
        titleView.setTextColor(Color.WHITE);
        titleView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18);
        titleView.setTypeface(Typeface.DEFAULT_BOLD);
        titleView.setPadding(0, dp(4), 0, dp(4));
        root.addView(titleView);

        TextView summaryView = new TextView(this);
        String saveNote = (storageAllow && !TextUtils.isEmpty(strSavePath))
                ? "\nSaved to: " + strSavePath
                : "";
        String culpritNote = !TextUtils.isEmpty(triage.culprit)
                ? "\nSuspected source: " + triage.culprit
                : "";
        StringBuilder suggestionsText = new StringBuilder();
        for (String s : triage.suggestions) {
            suggestionsText.append("\n • ").append(s);
        }
        summaryView.setText(triage.explanation + culpritNote + suggestionsText + saveNote);
        summaryView.setTextColor(Color.parseColor("#CCCCCC"));
        summaryView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        summaryView.setPadding(dp(12), dp(10), dp(12), dp(10));
        GradientDrawable cardBg = new GradientDrawable();
        cardBg.setColor(Color.parseColor("#1A1A1F"));
        cardBg.setCornerRadius(dp(10));
        cardBg.setStroke(dp(1), Color.parseColor("#33FF7A00"));
        summaryView.setBackground(cardBg);
        LinearLayout.LayoutParams cardLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        cardLp.topMargin = dp(6);
        cardLp.bottomMargin = dp(10);
        root.addView(summaryView, cardLp);

        // Scrollable monospace report area
        ScrollView vScroll = new ScrollView(this);
        GradientDrawable codeBg = new GradientDrawable();
        codeBg.setColor(Color.parseColor("#121216"));
        codeBg.setCornerRadius(dp(8));
        codeBg.setStroke(dp(1), Color.parseColor("#2A2A32"));
        vScroll.setBackground(codeBg);
        int codePad = dp(10);
        vScroll.setPadding(codePad, codePad, codePad, codePad);

        HorizontalScrollView hScroll = new HorizontalScrollView(this);
        TextView traceView = new TextView(this);
        traceView.setText(fullReport);
        traceView.setTextColor(Color.parseColor("#E8E8EE"));
        traceView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        traceView.setTypeface(Typeface.MONOSPACE);
        traceView.setTextIsSelectable(true);
        hScroll.addView(traceView);
        vScroll.addView(hScroll);

        LinearLayout.LayoutParams scrollLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f);
        root.addView(vScroll, scrollLp);

        // Action buttons row
        LinearLayout actions = new LinearLayout(this);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        actions.setGravity(Gravity.END);
        LinearLayout.LayoutParams actionsLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        actionsLp.topMargin = dp(10);

        Button copyBtn = makeButton("Copy Full Report", "#FF6B00", Color.WHITE);
        copyBtn.setOnClickListener(v -> {
            ClipboardManager mgr = (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
            if (mgr != null) {
                mgr.setPrimaryClip(ClipData.newPlainText("Morphyz Crash Report", fullReport));
                Toast.makeText(this, "Copied to clipboard", Toast.LENGTH_SHORT).show();
            }
        });

        Button shareBtn = makeButton("Share", "#26262E", Color.WHITE);
        shareBtn.setOnClickListener(v -> {
            Intent share = new Intent(Intent.ACTION_SEND);
            share.setType("text/plain");
            share.putExtra(Intent.EXTRA_SUBJECT, "Morphyz Launcher Crash Report");
            share.putExtra(Intent.EXTRA_TEXT, fullReport);
            startActivity(Intent.createChooser(share, getString(R.string.main_share_logs)));
        });

        Button restartBtn = makeButton(getString(R.string.global_restart), "#26262E", Color.WHITE);
        restartBtn.setOnClickListener(v -> {
            startActivity(new Intent(FatalErrorActivity.this, LauncherActivity.class));
            finish();
        });

        Button closeBtn = makeButton(getString(android.R.string.ok), "#26262E", Color.WHITE);
        closeBtn.setOnClickListener(v -> finish());

        actions.addView(copyBtn, buttonLp());
        actions.addView(shareBtn, buttonLp());
        actions.addView(restartBtn, buttonLp());
        actions.addView(closeBtn, buttonLp());
        root.addView(actions, actionsLp);

        setContentView(root);
    }

    private String readRecentLogTail() {
        File extDir = getExternalFilesDir(null);
        if (extDir == null) return "";
        File latest = new File(extDir, "latestlog.txt");
        File prev = new File(extDir, "previouslog.txt");
        File target = (latest.isFile() && latest.length() > 128) ? latest
                : (prev.isFile() && prev.length() > 0) ? prev : latest;
        if (!target.isFile() || target.length() == 0) return "";
        try (FileInputStream in = new FileInputStream(target)) {
            long len = target.length();
            int maxBytes = 24 * 1024;
            if (len > maxBytes) {
                //noinspection ResultOfMethodCallIgnored
                in.skip(len - maxBytes);
            }
            byte[] buf = new byte[(int) Math.min(len, maxBytes)];
            int read = in.read(buf);
            if (read <= 0) return "";
            return "[" + target.getName() + "]\n" + new String(buf, 0, read, StandardCharsets.UTF_8);
        } catch (Throwable ignored) {
            return "";
        }
    }

    private Button makeButton(String label, String hexBg, int textColor) {
        Button b = new Button(this);
        b.setText(label);
        b.setAllCaps(false);
        b.setTextColor(textColor);
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Color.parseColor(hexBg));
        bg.setCornerRadius(dp(8));
        b.setBackground(bg);
        b.setPadding(dp(14), dp(8), dp(14), dp(8));
        return b;
    }

    private LinearLayout.LayoutParams buttonLp() {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.leftMargin = dp(8);
        return lp;
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    public static void showError(Context ctx, String savePath, boolean storageAllow, Throwable th) {
        Intent fatalErrorIntent = new Intent(ctx, FatalErrorActivity.class);
        fatalErrorIntent.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TASK);
        fatalErrorIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        fatalErrorIntent.putExtra("throwable", th);
        fatalErrorIntent.putExtra("savePath", savePath);
        fatalErrorIntent.putExtra("storageAllow", storageAllow);
        ctx.startActivity(fatalErrorIntent);
    }

    public static void showErrorText(Context ctx, String rawErrorText, String savePath) {
        Intent fatalErrorIntent = new Intent(ctx, FatalErrorActivity.class);
        fatalErrorIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        fatalErrorIntent.putExtra(EXTRA_RAW_TEXT, rawErrorText);
        fatalErrorIntent.putExtra("savePath", savePath);
        fatalErrorIntent.putExtra("storageAllow", savePath != null && !"unavailable".equals(savePath));
        ctx.startActivity(fatalErrorIntent);
    }
}
