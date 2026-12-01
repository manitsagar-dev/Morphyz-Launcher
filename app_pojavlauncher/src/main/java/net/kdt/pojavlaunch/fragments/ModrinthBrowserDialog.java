package net.kdt.pojavlaunch.fragments;

import static net.kdt.pojavlaunch.PojavApplication.sExecutorService;

import android.app.Dialog;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.Editable;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import net.kdt.pojavlaunch.JMinecraftVersionList;
import net.kdt.pojavlaunch.Tools;
import net.kdt.pojavlaunch.utils.DownloadUtils;
import net.kdt.pojavlaunch.value.launcherprofiles.MinecraftProfile;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Self-contained Modrinth content browser (Mods / Shaders / Resource Packs)
 * integrated directly inside Morphyz Launcher's Profile Editor.
 * Auto-detects the profile's Minecraft version and mod loader (Fabric / Quilt / Forge / NeoForge)
 * and downloads compatible artifacts directly into the profile's game directory.
 */
public final class ModrinthBrowserDialog {

    private static final String MODRINTH_API = "https://api.modrinth.com/v2";
    private static final String USER_AGENT = "MorphyzLauncher/1.0 (github.com/manitsagar-dev/Morphyz-Launcher)";

    private ModrinthBrowserDialog() {}

    private static final class ProjectHit {
        String projectId;
        String title;
        String description;
        String author;
        int downloads;
    }

    public static void show(@NonNull Context ctx, @NonNull MinecraftProfile tempProfile) {
        final String resolvedMcVer = resolveBaseMcVersion(tempProfile.lastVersionId);
        final String resolvedLoader = detectLoader(tempProfile.lastVersionId);
        final File gameDir = Tools.getGameDirPath(tempProfile);

        Dialog dialog = new Dialog(ctx);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);

        LinearLayout root = new LinearLayout(ctx);
        root.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable rootBg = new GradientDrawable();
        rootBg.setColor(Color.parseColor("#111116"));
        rootBg.setCornerRadius(dp(ctx, 14));
        rootBg.setStroke(dp(ctx, 1), Color.parseColor("#44FF7A00"));
        root.setBackground(rootBg);
        int pad = dp(ctx, 14);
        root.setPadding(pad, pad, pad, pad);

        // Header
        LinearLayout header = new LinearLayout(ctx);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);

        LinearLayout titleCol = new LinearLayout(ctx);
        titleCol.setOrientation(LinearLayout.VERTICAL);
        TextView title = new TextView(ctx);
        title.setText("Modrinth Browser");
        title.setTextColor(Color.WHITE);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        titleCol.addView(title);

        TextView subtitle = new TextView(ctx);
        String verInfo = TextUtils.isEmpty(resolvedMcVer) ? "All MC versions" : ("MC " + resolvedMcVer);
        String loaderInfo = TextUtils.isEmpty(resolvedLoader) ? "any loader" : resolvedLoader.toUpperCase(Locale.ROOT);
        subtitle.setText(verInfo + " • " + loaderInfo + " • " + gameDir.getName());
        subtitle.setTextColor(Color.parseColor("#FF9A2E"));
        subtitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        titleCol.addView(subtitle);

        header.addView(titleCol, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        Button closeBtn = makeChip(ctx, "Close", false);
        closeBtn.setOnClickListener(v -> dialog.dismiss());
        header.addView(closeBtn);
        root.addView(header);

        // Category tabs: Mods / Shaders / Resource Packs + All-versions toggle
        LinearLayout tabRow = new LinearLayout(ctx);
        tabRow.setOrientation(LinearLayout.HORIZONTAL);
        tabRow.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams tabLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tabLp.topMargin = dp(ctx, 10);
        tabLp.bottomMargin = dp(ctx, 8);

        final String[] activeType = {"mod"};
        final boolean[] filterByVersion = {!TextUtils.isEmpty(resolvedMcVer)};

        Button tabMod = makeChip(ctx, "Mods", true);
        Button tabShader = makeChip(ctx, "Shaders", false);
        Button tabRp = makeChip(ctx, "Resource Packs", false);
        Button verFilterBtn = makeChip(ctx, filterByVersion[0] ? ("Filter: " + resolvedMcVer) : "Filter: Any MC", filterByVersion[0]);

        LinearLayout.LayoutParams gap = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        gap.rightMargin = dp(ctx, 6);
        tabRow.addView(tabMod, gap);
        LinearLayout.LayoutParams gap2 = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        gap2.rightMargin = dp(ctx, 6);
        tabRow.addView(tabShader, gap2);
        LinearLayout.LayoutParams gap3 = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        gap3.rightMargin = dp(ctx, 6);
        tabRow.addView(tabRp, gap3);
        tabRow.addView(verFilterBtn);
        root.addView(tabRow, tabLp);

        // Search box + button
        LinearLayout searchRow = new LinearLayout(ctx);
        searchRow.setOrientation(LinearLayout.HORIZONTAL);
        searchRow.setGravity(Gravity.CENTER_VERTICAL);

        EditText searchInput = new EditText(ctx);
        searchInput.setHint("Search Sodium, Fabric API, Iris, Lithium...");
        searchInput.setHintTextColor(Color.parseColor("#777784"));
        searchInput.setTextColor(Color.WHITE);
        searchInput.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        searchInput.setSingleLine(true);
        GradientDrawable inputBg = new GradientDrawable();
        inputBg.setColor(Color.parseColor("#1B1B22"));
        inputBg.setCornerRadius(dp(ctx, 8));
        inputBg.setStroke(dp(ctx, 1), Color.parseColor("#2E2E38"));
        searchInput.setBackground(inputBg);
        searchInput.setPadding(dp(ctx, 12), dp(ctx, 8), dp(ctx, 12), dp(ctx, 8));

        Button searchBtn = makeChip(ctx, "Search", true);
        LinearLayout.LayoutParams sInLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        sInLp.rightMargin = dp(ctx, 8);
        searchRow.addView(searchInput, sInLp);
        searchRow.addView(searchBtn);
        root.addView(searchRow);

        // Progress indicator
        ProgressBar spinner = new ProgressBar(ctx);
        spinner.setVisibility(View.GONE);
        LinearLayout.LayoutParams spinLp = new LinearLayout.LayoutParams(dp(ctx, 28), dp(ctx, 28));
        spinLp.gravity = Gravity.CENTER_HORIZONTAL;
        spinLp.topMargin = dp(ctx, 8);
        root.addView(spinner, spinLp);

        // Results list
        ScrollView resultsScroll = new ScrollView(ctx);
        LinearLayout resultsContainer = new LinearLayout(ctx);
        resultsContainer.setOrientation(LinearLayout.VERTICAL);
        resultsScroll.addView(resultsContainer);
        LinearLayout.LayoutParams scrollLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f);
        scrollLp.topMargin = dp(ctx, 10);
        root.addView(resultsScroll, scrollLp);

        final int[] searchSeq = {0};
        Runnable triggerSearch = () -> {
            final int mySeq = ++searchSeq[0];
            final String query = searchInput.getText().toString().trim();
            final String pType = activeType[0];
            final String mcVer = filterByVersion[0] ? resolvedMcVer : null;
            final String loader = "mod".equals(pType) ? resolvedLoader : null;

            spinner.setVisibility(View.VISIBLE);
            resultsContainer.removeAllViews();

            sExecutorService.execute(() -> {
                try {
                    List<ProjectHit> hits = searchModrinth(query, pType, mcVer, loader);
                    Tools.runOnUiThread(() -> {
                        if (mySeq != searchSeq[0]) return;
                        spinner.setVisibility(View.GONE);
                        populateResults(ctx, resultsContainer, hits, pType, mcVer, loader, gameDir);
                    });
                } catch (Throwable t) {
                    Tools.runOnUiThread(() -> {
                        if (mySeq != searchSeq[0]) return;
                        spinner.setVisibility(View.GONE);
                        TextView err = new TextView(ctx);
                        err.setText("Failed to query Modrinth: " + t.getMessage());
                        err.setTextColor(Color.parseColor("#FF8A80"));
                        err.setPadding(dp(ctx, 8), dp(ctx, 12), dp(ctx, 8), dp(ctx, 12));
                        resultsContainer.addView(err);
                    });
                }
            });
        };

        View.OnClickListener tabUpdater = v -> {
            if (v == tabMod) activeType[0] = "mod";
            else if (v == tabShader) activeType[0] = "shader";
            else if (v == tabRp) activeType[0] = "resourcepack";
            styleChip(ctx, tabMod, "mod".equals(activeType[0]));
            styleChip(ctx, tabShader, "shader".equals(activeType[0]));
            styleChip(ctx, tabRp, "resourcepack".equals(activeType[0]));
            triggerSearch.run();
        };
        tabMod.setOnClickListener(tabUpdater);
        tabShader.setOnClickListener(tabUpdater);
        tabRp.setOnClickListener(tabUpdater);

        verFilterBtn.setOnClickListener(v -> {
            if (TextUtils.isEmpty(resolvedMcVer)) {
                Toast.makeText(ctx, "Select a profile version first to filter by MC version.", Toast.LENGTH_SHORT).show();
                return;
            }
            filterByVersion[0] = !filterByVersion[0];
            verFilterBtn.setText(filterByVersion[0] ? ("Filter: " + resolvedMcVer) : "Filter: Any MC");
            styleChip(ctx, verFilterBtn, filterByVersion[0]);
            triggerSearch.run();
        });

        searchBtn.setOnClickListener(v -> triggerSearch.run());
        searchInput.setOnEditorActionListener((v, actionId, event) -> {
            triggerSearch.run();
            return true;
        });

        triggerSearch.run();

        dialog.setContentView(root);
        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawableResource(android.R.color.transparent);
            int w = (int) (ctx.getResources().getDisplayMetrics().widthPixels * 0.94f);
            int h = (int) (ctx.getResources().getDisplayMetrics().heightPixels * 0.88f);
            dialog.getWindow().setLayout(w, h);
        }
        dialog.show();
    }

    private static void populateResults(Context ctx, LinearLayout container, List<ProjectHit> hits,
                                        String projectType, @Nullable String mcVer,
                                        @Nullable String loader, File gameDir) {
        container.removeAllViews();
        if (hits.isEmpty()) {
            TextView empty = new TextView(ctx);
            empty.setText("No matching projects found on Modrinth. Try toggling 'Filter: Any MC' or refining your search.");
            empty.setTextColor(Color.parseColor("#AAAAAF"));
            empty.setPadding(dp(ctx, 8), dp(ctx, 16), dp(ctx, 8), dp(ctx, 16));
            container.addView(empty);
            return;
        }
        File targetSubdir = new File(gameDir, subdirFor(projectType));
        for (ProjectHit hit : hits) {
            LinearLayout card = new LinearLayout(ctx);
            card.setOrientation(LinearLayout.HORIZONTAL);
            card.setGravity(Gravity.CENTER_VERTICAL);
            GradientDrawable cardBg = new GradientDrawable();
            cardBg.setColor(Color.parseColor("#191920"));
            cardBg.setCornerRadius(dp(ctx, 10));
            cardBg.setStroke(dp(ctx, 1), Color.parseColor("#262630"));
            card.setBackground(cardBg);
            int pad = dp(ctx, 11);
            card.setPadding(pad, pad, pad, pad);

            LinearLayout infoCol = new LinearLayout(ctx);
            infoCol.setOrientation(LinearLayout.VERTICAL);

            TextView nameView = new TextView(ctx);
            nameView.setText(hit.title);
            nameView.setTextColor(Color.WHITE);
            nameView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f);
            nameView.setTypeface(Typeface.DEFAULT_BOLD);
            infoCol.addView(nameView);

            TextView metaView = new TextView(ctx);
            metaView.setText("by " + hit.author + " • " + formatDownloads(hit.downloads) + " downloads");
            metaView.setTextColor(Color.parseColor("#FF9A2E"));
            metaView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f);
            infoCol.addView(metaView);

            TextView descView = new TextView(ctx);
            descView.setText(hit.description);
            descView.setTextColor(Color.parseColor("#B8B8C4"));
            descView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
            descView.setMaxLines(2);
            descView.setEllipsize(TextUtils.TruncateAt.END);
            descView.setPadding(0, dp(ctx, 3), 0, 0);
            infoCol.addView(descView);

            LinearLayout.LayoutParams infoLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            infoLp.rightMargin = dp(ctx, 10);
            card.addView(infoCol, infoLp);

            Button installBtn = makeChip(ctx, "Install", true);
            installBtn.setOnClickListener(v -> installProject(ctx, installBtn, hit, mcVer, loader, targetSubdir));
            card.addView(installBtn);

            LinearLayout.LayoutParams cardLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            cardLp.bottomMargin = dp(ctx, 8);
            container.addView(card, cardLp);
        }
    }

    private static void installProject(Context ctx, Button btn, ProjectHit hit,
                                       @Nullable String mcVer, @Nullable String loader,
                                       File targetSubdir) {
        btn.setEnabled(false);
        btn.setText("Installing…");
        sExecutorService.execute(() -> {
            try {
                JSONObject fileObj = resolveLatestCompatibleFile(hit.projectId, mcVer, loader);
                if (fileObj == null && mcVer != null) {
                    // Fallback: try without strict MC version if snapshot/26.x tag differs slightly
                    fileObj = resolveLatestCompatibleFile(hit.projectId, null, loader);
                }
                if (fileObj == null) {
                    throw new RuntimeException("No compatible release file found for this loader/version.");
                }
                String downloadUrl = fileObj.getString("url");
                String filename = fileObj.getString("filename");
                if (!targetSubdir.exists() && !targetSubdir.mkdirs()) {
                    // ignore
                }
                File outFile = new File(targetSubdir, filename);
                DownloadUtils.downloadFile(downloadUrl, outFile);
                Tools.runOnUiThread(() -> {
                    btn.setText("Installed ✓");
                    styleChip(ctx, btn, false);
                    Toast.makeText(ctx, "Installed " + filename + " into " + targetSubdir.getName() + "/", Toast.LENGTH_SHORT).show();
                });
            } catch (Throwable t) {
                Tools.runOnUiThread(() -> {
                    btn.setEnabled(true);
                    btn.setText("Retry");
                    Toast.makeText(ctx, "Install failed: " + t.getMessage(), Toast.LENGTH_LONG).show();
                });
            }
        });
    }

    private static List<ProjectHit> searchModrinth(String query, String projectType,
                                                   @Nullable String mcVer, @Nullable String loader) throws Exception {
        List<String> facetGroups = new ArrayList<>();
        facetGroups.add("[\"project_type:" + projectType + "\"]");
        if (!TextUtils.isEmpty(mcVer)) {
            facetGroups.add("[\"versions:" + mcVer + "\"]");
        }
        if ("mod".equals(projectType) && !TextUtils.isEmpty(loader)) {
            facetGroups.add("[\"categories:" + loader + "\"]");
        }
        String facetsJson = "[" + TextUtils.join(",", facetGroups) + "]";
        String url = MODRINTH_API + "/search?limit=25"
                + "&query=" + URLEncoder.encode(query, "UTF-8")
                + "&facets=" + URLEncoder.encode(facetsJson, "UTF-8");

        String body = httpGet(url);
        JSONObject root = new JSONObject(body);
        JSONArray hitsArr = root.getJSONArray("hits");
        List<ProjectHit> out = new ArrayList<>(hitsArr.length());
        for (int i = 0; i < hitsArr.length(); i++) {
            JSONObject h = hitsArr.getJSONObject(i);
            ProjectHit item = new ProjectHit();
            item.projectId = h.optString("project_id");
            item.title = h.optString("title", "Untitled");
            item.description = h.optString("description", "");
            item.author = h.optString("author", "Unknown");
            item.downloads = h.optInt("downloads", 0);
            out.add(item);
        }
        return out;
    }

    @Nullable
    private static JSONObject resolveLatestCompatibleFile(String projectId,
                                                          @Nullable String mcVer,
                                                          @Nullable String loader) throws Exception {
        StringBuilder url = new StringBuilder(MODRINTH_API)
                .append("/project/").append(URLEncoder.encode(projectId, "UTF-8"))
                .append("/version?");
        boolean first = true;
        if (!TextUtils.isEmpty(loader)) {
            url.append("loaders=").append(URLEncoder.encode("[\"" + loader + "\"]", "UTF-8"));
            first = false;
        }
        if (!TextUtils.isEmpty(mcVer)) {
            if (!first) url.append('&');
            url.append("game_versions=").append(URLEncoder.encode("[\"" + mcVer + "\"]", "UTF-8"));
        }
        String body = httpGet(url.toString());
        JSONArray versions = new JSONArray(body);
        if (versions.length() == 0) return null;
        JSONObject v0 = versions.getJSONObject(0);
        JSONArray files = v0.optJSONArray("files");
        if (files == null || files.length() == 0) return null;
        for (int i = 0; i < files.length(); i++) {
            JSONObject f = files.getJSONObject(i);
            if (f.optBoolean("primary", false)) return f;
        }
        return files.getJSONObject(0);
    }

    private static String httpGet(String urlStr) throws Exception {
        HttpURLConnection conn = (HttpURLConnection) new URL(urlStr).openConnection();
        conn.setRequestMethod("GET");
        conn.setConnectTimeout(12000);
        conn.setReadTimeout(15000);
        conn.setRequestProperty("User-Agent", USER_AGENT);
        conn.setRequestProperty("Accept", "application/json");
        int code = conn.getResponseCode();
        InputStream stream = (code >= 200 && code < 300) ? conn.getInputStream() : conn.getErrorStream();
        if (stream == null) throw new RuntimeException("HTTP " + code);
        try (InputStream in = stream; ByteArrayOutputStream bos = new ByteArrayOutputStream()) {
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) bos.write(buf, 0, n);
            String resp = new String(bos.toByteArray(), StandardCharsets.UTF_8);
            if (code < 200 || code >= 300) {
                throw new RuntimeException("HTTP " + code + ": " + resp);
            }
            return resp;
        } finally {
            conn.disconnect();
        }
    }

    private static String subdirFor(String type) {
        if ("shader".equals(type)) return "shaderpacks";
        if ("resourcepack".equals(type)) return "resourcepacks";
        return "mods";
    }

    @Nullable
    private static String resolveBaseMcVersion(@Nullable String versionId) {
        if (TextUtils.isEmpty(versionId) || "Unknown".equalsIgnoreCase(versionId)) return null;
        try {
            File jsonFile = new File(Tools.DIR_HOME_VERSION, versionId + "/" + versionId + ".json");
            if (jsonFile.isFile()) {
                JMinecraftVersionList.Version v = Tools.GLOBAL_GSON.fromJson(
                        Tools.read(jsonFile.getAbsolutePath()), JMinecraftVersionList.Version.class);
                if (v != null && !TextUtils.isEmpty(v.inheritsFrom)) {
                    return v.inheritsFrom;
                }
            }
        } catch (Throwable ignored) {}
        // Heuristic for e.g. "fabric-loader-0.20.1-26.3" -> "26.3"
        String lower = versionId.toLowerCase(Locale.ROOT);
        if (lower.startsWith("fabric-loader-") || lower.startsWith("quilt-loader-")) {
            int lastDash = versionId.lastIndexOf('-');
            if (lastDash > 0 && lastDash + 1 < versionId.length()) {
                return versionId.substring(lastDash + 1);
            }
        }
        return versionId;
    }

    @Nullable
    private static String detectLoader(@Nullable String versionId) {
        if (TextUtils.isEmpty(versionId)) return null;
        String l = versionId.toLowerCase(Locale.ROOT);
        if (l.contains("neoforge")) return "neoforge";
        if (l.contains("fabric")) return "fabric";
        if (l.contains("quilt")) return "quilt";
        if (l.contains("forge")) return "forge";
        return "fabric"; // sensible default when browsing mods on vanilla/new profile
    }

    private static String formatDownloads(int n) {
        if (n >= 1_000_000) return String.format(Locale.US, "%.1fM", n / 1_000_000f);
        if (n >= 1_000) return String.format(Locale.US, "%.1fK", n / 1_000f);
        return String.valueOf(n);
    }

    private static Button makeChip(Context ctx, String text, boolean active) {
        Button b = new Button(ctx);
        b.setText(text);
        b.setAllCaps(false);
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
        b.setMinimumHeight(0);
        b.setMinimumWidth(0);
        b.setMinHeight(0);
        b.setMinWidth(0);
        b.setPadding(dp(ctx, 11), dp(ctx, 7), dp(ctx, 11), dp(ctx, 7));
        styleChip(ctx, b, active);
        return b;
    }

    private static void styleChip(Context ctx, Button b, boolean active) {
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Color.parseColor(active ? "#FF6B00" : "#22222B"));
        bg.setCornerRadius(dp(ctx, 8));
        b.setBackground(bg);
        b.setTextColor(active ? Color.WHITE : Color.parseColor("#D0D0DA"));
    }

    private static int dp(Context ctx, int v) {
        return Math.round(v * ctx.getResources().getDisplayMetrics().density);
    }
}
