package com.mosaabai.fleetcommander;

import android.accessibilityservice.AccessibilityService;
import android.content.SharedPreferences;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;

import java.util.ArrayDeque;
import java.util.HashSet;
import java.util.Set;

public class FleetScreenReaderService extends AccessibilityService {
    private static final String PREFS = "fleet_commander_capture";
    private static volatile String latestText = "";
    private static volatile String latestPackage = "";
    private static volatile long latestAt = 0L;

    private SharedPreferences prefs() {
        return getSharedPreferences(PREFS, MODE_PRIVATE);
    }

    @Override
    public void onAccessibilityEvent(AccessibilityEvent event) {
        if (event == null || event.getPackageName() == null) return;
        String packageName = event.getPackageName().toString();
        if (packageName.isEmpty()) return;

        if (!getPackageName().equals(packageName)
            && !packageName.startsWith("com.android.")
            && !packageName.startsWith("com.google.android.inputmethod")) {
            if (event.getEventType() == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
                prefs().edit().putString("last_seen_package", packageName).apply();
            }
        }

        String selected = prefs().getString("selected_package", "");
        boolean captureEnabled = prefs().getBoolean("capture_enabled", false);
        if (!captureEnabled || selected.isEmpty() || !selected.equals(packageName)) return;
        int type = event.getEventType();
        if (type != AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED
            && type != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return;

        AccessibilityNodeInfo root;
        try {
            root = getRootInActiveWindow();
        } catch (Exception error) {
            return;
        }
        if (root == null) return;

        StringBuilder output = new StringBuilder();
        Set<String> seen = new HashSet<>();
        ArrayDeque<AccessibilityNodeInfo> queue = new ArrayDeque<>();
        queue.add(root);
        int visited = 0;
        while (!queue.isEmpty() && visited < 90 && output.length() < 4800) {
            AccessibilityNodeInfo node = queue.removeFirst();
            visited++;
            try {
                if (node.isVisibleToUser() && !node.isPassword() && !node.isEditable()) {
                    CharSequence text = node.getText();
                    CharSequence description = node.getContentDescription();
                    appendUnique(output, seen, text);
                    appendUnique(output, seen, description);
                }
                for (int i = 0; i < node.getChildCount() && visited + queue.size() < 90; i++) {
                    AccessibilityNodeInfo child = node.getChild(i);
                    if (child != null) queue.addLast(child);
                }
            } catch (Exception ignored) {
                // A view can disappear while an accessibility event is being processed.
            }
        }

        String snapshot = output.toString().trim();
        if (snapshot.length() >= 8 && !snapshot.equals(latestText)) {
            latestText = snapshot.substring(0, Math.min(snapshot.length(), 4800));
            latestPackage = packageName;
            latestAt = System.currentTimeMillis();
        }
    }

    private void appendUnique(StringBuilder output, Set<String> seen, CharSequence raw) {
        if (raw == null) return;
        String text = raw.toString().trim().replaceAll("\\s+", " ");
        if (text.isEmpty() || text.length() < 2 || !seen.add(text)) return;
        if (output.length() > 0) output.append(" · ");
        output.append(text);
    }

    public static synchronized String consumeLatest() {
        String value = latestText;
        latestText = "";
        return value;
    }

    public static synchronized void clearLatest() {
        latestText = "";
        latestPackage = "";
        latestAt = 0L;
    }

    @Override
    public void onInterrupt() {
        clearLatest();
    }

    @Override
    public void onDestroy() {
        clearLatest();
        super.onDestroy();
    }
}
