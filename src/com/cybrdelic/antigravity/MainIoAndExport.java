package com.cybrdelic.antigravity;

import android.content.ContentResolver;
import android.content.Context;
import android.content.Intent;
import android.content.res.AssetFileDescriptor;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.os.Handler;
import android.provider.OpenableColumns;
import android.text.Editable;
import android.text.TextWatcher;

import java.io.InputStream;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

/** Shared attachment I/O, prompt composition, Markdown export, and async helpers for MainActivity. */
final class MainIoAndExport {
    private MainIoAndExport() {}

    static TextWatcher afterTextChanged(final Consumer<String> onAfter) {
        return new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {}
            @Override public void afterTextChanged(Editable e) {
                if (onAfter != null) onAfter.accept(e != null ? e.toString() : "");
            }
        };
    }

    static <T> void runAsync(ExecutorService exec, Handler main, Callable<T> work,
                             BooleanSupplier isDestroyed, Consumer<T> onOk, Consumer<String> onErr) {
        exec.execute(() -> {
            try {
                final T res = work.call();
                main.post(() -> {
                    if (isDestroyed.getAsBoolean()) return;
                    if (onOk != null) onOk.accept(res);
                });
            } catch (Exception e) {
                final String msg = (e.getMessage() != null && !e.getMessage().isEmpty())
                    ? e.getMessage() : e.getClass().getSimpleName();
                main.post(() -> {
                    if (isDestroyed.getAsBoolean()) return;
                    if (onErr != null) onErr.accept(msg);
                });
            }
        });
    }

    static String queryUriDisplayName(ContentResolver cr, Uri uri) {
        try (Cursor cur = cr.query(uri, null, null, null, null)) {
            if (cur != null && cur.moveToFirst()) {
                int idx = cur.getColumnIndex(OpenableColumns.DISPLAY_NAME);
                if (idx >= 0) {
                    String n = cur.getString(idx);
                    if (n != null && !n.isEmpty()) return n;
                }
            }
        } catch (Exception ignored) {}
        return "attachment.bin";
    }

    static long queryUriSize(ContentResolver cr, Uri uri) {
        try (Cursor cur = cr.query(uri, new String[]{OpenableColumns.SIZE}, null, null, null)) {
            if (cur != null && cur.moveToFirst()) {
                int idx = cur.getColumnIndex(OpenableColumns.SIZE);
                if (idx >= 0 && !cur.isNull(idx)) return cur.getLong(idx);
            }
        } catch (Exception ignored) {}
        try (AssetFileDescriptor afd = cr.openAssetFileDescriptor(uri, "r")) {
            if (afd != null && afd.getLength() >= 0) return afd.getLength();
        } catch (Exception ignored) {}
        return -1L;
    }

    static Bitmap decodeLocalThumb(ContentResolver cr, Uri uri) {
        try {
            BitmapFactory.Options bounds = new BitmapFactory.Options();
            bounds.inJustDecodeBounds = true;
            try (InputStream is = cr.openInputStream(uri)) {
                if (is != null) BitmapFactory.decodeStream(is, null, bounds);
            }
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null;
            int sample = 1;
            while ((bounds.outWidth / sample) > 160 || (bounds.outHeight / sample) > 160) sample *= 2;
            BitmapFactory.Options opts = new BitmapFactory.Options();
            opts.inSampleSize = sample;
            try (InputStream is = cr.openInputStream(uri)) {
                return is != null ? BitmapFactory.decodeStream(is, null, opts) : null;
            }
        } catch (Throwable ignored) {
            return null;
        }
    }

    static String composeFinalPrompt(String rawPrompt, List<Models.AttachmentDraft> drafts) {
        StringBuilder sb = new StringBuilder();
        for (Models.AttachmentDraft d : drafts) {
            if (d != null && d.isQuote && !d.quoteText.isEmpty()) {
                sb.append("[Regarding ").append(d.name).append("]\n");
                for (String l : d.quoteText.split("\n")) {
                    sb.append("> ").append(l).append('\n');
                }
                sb.append('\n');
            }
        }
        sb.append(rawPrompt != null ? rawPrompt.trim() : "");
        return sb.toString().trim();
    }

    static String providerDisplayName(String prov) {
        if ("codex".equalsIgnoreCase(prov)) return "Codex";
        if ("claude".equalsIgnoreCase(prov) || "claude-code".equalsIgnoreCase(prov)) return "Claude Code";
        return "Gemini";
    }

    static String buildConversationMarkdown(String title, List<Models.TimelineItem> items) {
        StringBuilder sb = new StringBuilder();
        sb.append("# ").append(title != null ? title : "Conversation").append("\n\n");
        if (items != null) {
            for (Models.TimelineItem ti : items) {
                if ("user".equals(ti.kind)) {
                    sb.append("## User\n\n").append(ti.text != null ? ti.text : "").append("\n\n");
                } else {
                    sb.append("## Assistant");
                    if (ti.model != null && !ti.model.isEmpty()) {
                        sb.append(" (").append(Models.formatModelHuman(ti.model)).append(")");
                    }
                    sb.append("\n\n");
                    if (ti.text != null && !ti.text.isEmpty()) {
                        sb.append(ti.text).append("\n\n");
                    }
                    if (!ti.filesChanged.isEmpty()) {
                        sb.append("**Files changed:** ");
                        for (int i = 0; i < ti.filesChanged.size(); i++) {
                            if (i > 0) sb.append(", ");
                            sb.append('`').append(ti.filesChanged.get(i).name).append('`');
                        }
                        sb.append("\n\n");
                    }
                }
            }
        }
        return sb.toString().trim();
    }

    static void shareOrCopyMarkdown(Context ctx, String title, String md, boolean share) {
        String safeMd = md != null ? md : "";
        final int maxBinderChars = 350_000;
        if (safeMd.length() > maxBinderChars) {
            safeMd = safeMd.substring(0, maxBinderChars) + "\n\n\u2026 [truncated for Android share limit]";
        }
        if (!share) {
            try {
                UiWidgets.copyText(ctx, safeMd);
            } catch (RuntimeException e) {
                android.widget.Toast.makeText(ctx, "Transcript too large to copy", android.widget.Toast.LENGTH_SHORT).show();
            }
            return;
        }
        try {
            Intent sendIntent = new Intent(Intent.ACTION_SEND);
            sendIntent.setType("text/plain");
            sendIntent.putExtra(Intent.EXTRA_SUBJECT, title != null ? title : "Conversation");
            sendIntent.putExtra(Intent.EXTRA_TEXT, safeMd);
            ctx.startActivity(Intent.createChooser(sendIntent, "Export Markdown"));
        } catch (RuntimeException e) {
            try {
                UiWidgets.copyText(ctx, safeMd);
                android.widget.Toast.makeText(ctx, "Share unavailable \u2014 copied to clipboard", android.widget.Toast.LENGTH_SHORT).show();
            } catch (RuntimeException ignored) {
                android.widget.Toast.makeText(ctx, "Export failed: transcript too large", android.widget.Toast.LENGTH_SHORT).show();
            }
        }
    }

    static boolean matchesListFilter(Models.ConversationItem c, String listFilter, long todayStartMs) {
        if ("active".equals(listFilter) && !(c.isRunning() || c.isStopping() || c.isNeedsAttention())) return false;
        if ("today".equals(listFilter) && !Models.isConversationToday(c, todayStartMs)) return false;
        if ("running".equals(listFilter) && !c.isRunning()) return false;
        if ("attention".equals(listFilter) && !c.isNeedsAttention()) return false;
        if ("stopped".equals(listFilter) && !c.isStopped()) return false;
        if ("codex".equals(listFilter) && !c.isCodex()) return false;
        if ("claude".equals(listFilter) && !c.isClaude()) return false;
        if ("gemini".equals(listFilter) && (c.isCodex() || c.isClaude())) return false;
        if ("pinned".equals(listFilter) && !c.pinned) return false;
        if ("starred".equals(listFilter) && !c.starred) return false;
        if ("archived".equals(listFilter) && !c.archived) return false;
        if (!"archived".equals(listFilter) && c.archived) return false;
        return true;
    }

    static long effectiveTreeActivityMs(Models.ConversationItem c, List<Models.ConversationItem> kids) {
        return Models.effectiveTreeActivityMs(c, kids);
    }

    static void sortConversationsList(List<Models.ConversationItem> list, final boolean sortByRecent) {
        Models.sortConversationsList(list, sortByRecent);
    }
}
