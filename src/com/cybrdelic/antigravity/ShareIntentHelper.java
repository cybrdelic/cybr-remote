package com.cybrdelic.antigravity;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import java.util.ArrayList;
import java.util.List;

/**
 * Pure & Android utility helpers for incoming ACTION_SEND share intents,
 * clean voice-to-prompt normalization, and prompt macro variable expansion.
 */
final class ShareIntentHelper {
    static final class SharePayload {
        String text = "";
        final List<Uri> uris = new ArrayList<>();

        boolean isEmpty() {
            return (text == null || text.trim().isEmpty()) && uris.isEmpty();
        }
    }

    private ShareIntentHelper() {}

    @SuppressWarnings("deprecation")
    static SharePayload extractSharePayload(Intent intent) {
        SharePayload out = new SharePayload();
        if (intent == null) return out;
        String action = intent.getAction();
        if (!Intent.ACTION_SEND.equals(action) && !Intent.ACTION_SEND_MULTIPLE.equals(action)) {
            return out;
        }
        String subject = intent.getStringExtra(Intent.EXTRA_SUBJECT);
        String text = intent.getStringExtra(Intent.EXTRA_TEXT);
        if (text != null && !text.trim().isEmpty()) {
            if (subject != null && !subject.trim().isEmpty() && !text.contains(subject.trim())) {
                out.text = subject.trim() + "\n" + text.trim();
            } else {
                out.text = text.trim();
            }
        }
        if (Intent.ACTION_SEND.equals(action)) {
            Uri single = intent.getParcelableExtra(Intent.EXTRA_STREAM);
            if (single != null) out.uris.add(single);
        } else {
            ArrayList<Uri> multi = intent.getParcelableArrayListExtra(Intent.EXTRA_STREAM);
            if (multi != null) {
                for (Uri u : multi) {
                    if (u != null) out.uris.add(u);
                }
            }
        }
        if (out.uris.isEmpty() && intent.getClipData() != null) {
            ClipData cd = intent.getClipData();
            for (int i = 0; i < cd.getItemCount(); i++) {
                Uri u = cd.getItemAt(i).getUri();
                if (u != null) out.uris.add(u);
            }
        }
        return out;
    }

    /**
     * Cleans raw Android speech recognition transcripts into crisp prompt text
     * (capitalizes first letter, converts spoken punctuation tokens, trims duplicates).
     */
    static String cleanVoicePrompt(String raw) {
        if (raw == null) return "";
        String s = raw.trim().replaceAll("\\s+", " ");
        if (s.isEmpty()) return "";
        s = s.replaceAll("(?i)\\s+new line\\s*", "\n")
             .replaceAll("(?i)\\s+period\\b", ".")
             .replaceAll("(?i)\\s+comma\\b", ",")
             .replaceAll("(?i)\\s+question mark\\b", "?")
             .replaceAll("(?i)\\s+colon\\b", ":");
        if (!s.isEmpty() && Character.isLowerCase(s.charAt(0))) {
            s = Character.toUpperCase(s.charAt(0)) + s.substring(1);
        }
        return s.trim();
    }

    /**
     * Expands {{workspace}} and {{clipboard}} placeholders inside saved prompt macros.
     */
    static String expandMacroBody(Context ctx, String body, String workspaceLabel) {
        if (body == null) return "";
        String ws = (workspaceLabel != null && !workspaceLabel.trim().isEmpty())
            ? workspaceLabel.trim() : "the current workspace";
        String out = body.replace("{{workspace}}", ws);
        if (out.contains("{{clipboard}}")) {
            String clip = "";
            try {
                ClipboardManager cm = (ClipboardManager) ctx.getSystemService(Context.CLIPBOARD_SERVICE);
                if (cm != null && cm.hasPrimaryClip() && cm.getPrimaryClip() != null && cm.getPrimaryClip().getItemCount() > 0) {
                    CharSequence cs = cm.getPrimaryClip().getItemAt(0).coerceToText(ctx);
                    if (cs != null) clip = cs.toString().trim();
                }
            } catch (Throwable ignored) {}
            out = out.replace("{{clipboard}}", clip);
        }
        return out;
    }
}
