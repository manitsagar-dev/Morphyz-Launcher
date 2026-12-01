package net.kdt.pojavlaunch.utils;

import android.app.ActivityManager;
import android.app.ApplicationExitInfo;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.Build;
import android.util.Log;

import androidx.annotation.NonNull;

import net.kdt.pojavlaunch.FatalErrorActivity;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Date;
import java.util.List;

/**
 * Captures why the game process died last time (Android 11+).
 *
 * <p>Minecraft runs inside the launcher process. A native crash (SIGSEGV in a GL/EGL
 * translation layer, driver abort, etc.) kills the process outright — no Java exception,
 * no crash report, no dialogue, not even a line in the profile log. The only system-level
 * breadcrumb left behind is the one this class reads: {@link ApplicationExitInfo} tells us
 * whether the process was signaled, aborted, low-memory-killed or ANR'd, with the signal
 * number and the faulting address the OS recorded.
 *
 * <p>After an abnormal exit, the next launch shows a copyable report (same screen as the
 * regular crash dialog) and writes {@code latest-exit-diagnostics.txt} to both the app
 * files dir and the app-specific external storage dir. Nothing happens at all on a normal
 * launch, so this is free to call on every startup.
 *
 * <p>Call from the MAIN (launcher) process only — never from {@code :game}/{@code :crash}.
 * The dialog is shown at most once per abnormal exit (tracked in shared preferences).
 */
public final class CrashDiagnostics {
	private static final String TAG = "CrashDiagnostics";
	private static final String FILE_NAME = "latest-exit-diagnostics.txt";
	private static final String PREFS_NAME = "morphyz_exit_diagnostics";
	private static final String KEY_LAST_SHOWN = "last_shown_exit_ts";
	/** Exits older than this are written to the file but never pop the dialog (ancient history). */
	private static final long DIALOG_MAX_AGE_MS = 72L * 60 * 60 * 1000L;

	private CrashDiagnostics() {
	}

	/** Throttle bookkeeping — resume events fire far more often than crashes. */
	private static volatile long sLastCheckMs = 0L;

	/**
	 * Cheap "check on every return to the launcher" version: runs at most once
	 * per 30 seconds per process. Safe to call from Activity.onResume().
	 */
	public static void recordPreviousExitThrottled(@NonNull Context context) {
		long now = System.currentTimeMillis();
		long last = sLastCheckMs;
		if (now - last < 30_000) {
			return;
		}
		sLastCheckMs = now;
		recordPreviousExit(context);
	}

	public static void recordPreviousExit(@NonNull Context context) {
		if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
			// ApplicationExitInfo does not exist before Android 11.
			return;
		}
		try {
			ActivityManager am = (ActivityManager) context.getSystemService(Context.ACTIVITY_SERVICE);
			List<ApplicationExitInfo> exits = am.getHistoricalProcessExitReasons(context.getPackageName(), 0, 10);
			if (exits == null || exits.isEmpty()) {
				return;
			}

			final long now = System.currentTimeMillis();
			StringBuilder report = new StringBuilder();
			report.append("MORPHYZ LAUNCHER previous process exits\n");
			report.append("Recorded: ").append(new Date(now)).append('\n');
			int abnormalCount = 0;
			long newestAbnormalTs = 0;
			for (ApplicationExitInfo exit : exits) {
				int reason = exit.getReason();
				boolean abnormal = isAbnormal(reason);

				report.append("----\n");
				report.append("process: ").append(exit.getProcessName()).append('\n');
				report.append("when: ").append(new Date(exit.getTimestamp())).append('\n');
				report.append("reason: ").append(reasonName(reason)).append('\n');
				report.append("status: ").append(exit.getStatus()).append('\n');
				report.append("importance: ").append(exit.getImportance()).append('\n');
				report.append("pss(kb): ").append(exit.getPss())
						.append("  rss(kb): ").append(exit.getRss()).append('\n');
				String description = exit.getDescription();
				report.append("description: ").append(description == null ? "<none>" : description).append('\n');

				if (abnormal) {
					abnormalCount++;
					newestAbnormalTs = Math.max(newestAbnormalTs, exit.getTimestamp());
				}
			}

			if (abnormalCount == 0) {
				return;
			}

			String text = report.toString();
			File reportFile = writeReportFile(context, text);
			Log.e(TAG, text);

			// Ancient exits stay in the file but must not pop a dialog.
			if (now - newestAbnormalTs > DIALOG_MAX_AGE_MS) {
				Log.w(TAG, "newest abnormal exit is older than 72h — written to file, dialog suppressed");
				return;
			}
			SharedPreferences prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
			long lastShown = prefs.getLong(KEY_LAST_SHOWN, 0L);
			if (newestAbnormalTs <= lastShown) {
				// This exact exit was already surfaced once — do not nag on every launch.
				return;
			}
			prefs.edit().putLong(KEY_LAST_SHOWN, newestAbnormalTs).apply();
			FatalErrorActivity.showErrorText(context, text,
					reportFile != null ? reportFile.getAbsolutePath() : "unavailable");
		} catch (Throwable t) {
			// Diagnostics must never take the launcher down with them.
			Log.w(TAG, "exit diagnostics unavailable", t);
		}
	}

	private static boolean isAbnormal(int reason) {
		// LMKD kills the game process with no Java exception when memory runs out;
		// DEPENDENCY_DIED covers companion processes dying under us. Both look
		// exactly like "crash to homescreen" with no log — so treat them as fatal too.
		return reason == ApplicationExitInfo.REASON_SIGNALED
				|| reason == ApplicationExitInfo.REASON_CRASH
				|| reason == ApplicationExitInfo.REASON_CRASH_NATIVE
				|| reason == ApplicationExitInfo.REASON_ANR
				|| reason == ApplicationExitInfo.REASON_LOW_MEMORY
				|| reason == ApplicationExitInfo.REASON_DEPENDENCY_DIED;
	}

	private static String reasonName(int reason) {
		switch (reason) {
			case ApplicationExitInfo.REASON_UNKNOWN: return "UNKNOWN";
			case ApplicationExitInfo.REASON_EXIT_SELF: return "EXIT_SELF";
			case ApplicationExitInfo.REASON_SIGNALED: return "SIGNALED";
			case ApplicationExitInfo.REASON_LOW_MEMORY: return "LOW_MEMORY";
			case ApplicationExitInfo.REASON_CRASH: return "CRASH";
			case ApplicationExitInfo.REASON_CRASH_NATIVE: return "CRASH_NATIVE";
			case ApplicationExitInfo.REASON_ANR: return "ANR";
			case ApplicationExitInfo.REASON_INITIALIZATION_FAILURE: return "INITIALIZATION_FAILURE";
			case ApplicationExitInfo.REASON_PERMISSION_CHANGE: return "PERMISSION_CHANGE";
			case ApplicationExitInfo.REASON_EXCESSIVE_RESOURCE_USAGE: return "EXCESSIVE_RESOURCE_USAGE";
			case ApplicationExitInfo.REASON_USER_REQUESTED: return "USER_REQUESTED";
			case ApplicationExitInfo.REASON_USER_STOPPED: return "USER_STOPPED";
			case ApplicationExitInfo.REASON_DEPENDENCY_DIED: return "DEPENDENCY_DIED";
			case ApplicationExitInfo.REASON_OTHER: return "OTHER";
			case ApplicationExitInfo.REASON_FREEZER: return "FREEZER";
			case ApplicationExitInfo.REASON_PACKAGE_STATE_CHANGE: return "PACKAGE_STATE_CHANGE";
			case ApplicationExitInfo.REASON_PACKAGE_UPDATED: return "PACKAGE_UPDATED";
			default: return "REASON_" + reason;
		}
	}

	private static File writeReportFile(@NonNull Context context, @NonNull String text) {
		File filesCopy = new File(context.getFilesDir(), FILE_NAME);
		File externalDir = context.getExternalFilesDir(null);
		File externalCopy = externalDir != null ? new File(externalDir, FILE_NAME) : null;

		File written = null;
		File[] candidates = externalCopy != null
				? new File[]{filesCopy, externalCopy}
				: new File[]{filesCopy};
		for (File candidate : candidates) {
			try (FileOutputStream out = new FileOutputStream(candidate)) {
				out.write(text.getBytes(StandardCharsets.UTF_8));
				if (written == null) {
					written = candidate;
				}
			} catch (Throwable ignored) {
				// Best effort — the dialog shows the text regardless.
			}
		}
		return written;
	}
}
