package com.jg.tvbridge.agent;

import android.content.Context;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import org.json.JSONArray;
import org.json.JSONObject;
import rikka.shizuku.Shizuku;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.lang.reflect.Method;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class SmartAutomation {
    private SmartAutomation() { }

    public static JSONObject execute(Context context, String instruction) throws Exception {
        if (!Shizuku.pingBinder())
            return failure("shizuku_not_running", "Shizuku no está iniciado en la TV.");
        if (Shizuku.checkSelfPermission() != PackageManager.PERMISSION_GRANTED)
            return failure("shizuku_permission_missing", "JG TV Bridge Agent no tiene autorización de Shizuku en la TV.");

        String lower = normalize(instruction);
        String requestedApp = extractApp(instruction, lower);
        String packageName = findPackage(context, requestedApp, lower);
        if (packageName == null)
            return failure("app_not_found_or_ambiguous", "No pude identificar una aplicación instalada de forma única. Comprueba el nombre que escribiste.");

        PackageManager manager = context.getPackageManager();
        ApplicationInfo appInfo = manager.getApplicationInfo(packageName, 0);
        String appLabel = manager.getApplicationLabel(appInfo).toString();
        Intent launch = manager.getLaunchIntentForPackage(packageName);
        if (launch == null)
            return failure("app_not_launchable", "Android no ofrece una actividad de inicio para " + appLabel + ".");
        launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        context.startActivity(launch);
        Thread.sleep(2200);

        String search = extractAfter(instruction, lower,
                new String[]{" y busca ", " busca ", " buscar "});
        String folder = extractAfter(instruction, lower,
                new String[]{" y entra en la carpeta ", " entra en la carpeta ",
                        " entra en carpeta ", " abre la carpeta ", " abre carpeta ",
                        " ve a la carpeta ", " ve a carpeta "});

        String xml = dumpUi();
        if (xml == null || xml.isEmpty())
            return failure("screen_inspection_unavailable",
                    "La aplicación se abrió, pero Android no permitió leer los controles de su pantalla. No voy a inventar una acción.");

        int controls = countNodes(xml);
        JSONObject result = new JSONObject()
                .put("app", appLabel)
                .put("package", packageName)
                .put("screenControlsDetected", controls);

        if (search != null && !search.trim().isEmpty()) {
            Node edit = findEditText(xml);
            if (edit == null) {
                Node searchControl = findTextControl(xml, new String[]{"buscar", "search", "lupa", "find"});
                if (searchControl != null) {
                    tap(searchControl);
                    Thread.sleep(700);
                    xml = dumpUi();
                    edit = xml == null ? null : findEditText(xml);
                }
            }
            if (edit == null)
                return failure("search_field_not_found",
                        "Abrí " + appLabel + ", pero no encontré un campo de búsqueda accesible en la pantalla actual.");
            tap(edit);
            Thread.sleep(250);
            typeText(search);
            runShell("input keyevent 66");
            Thread.sleep(1200);
            String after = dumpUi();
            if (after == null || after.isEmpty())
                return failure("search_result_not_verifiable", "Se envió el texto de búsqueda, pero no pude verificar la pantalla resultante.");
            saveScreen(context, packageName, after);
            result.put("action", "search")
                    .put("query", search)
                    .put("verified", true)
                    .put("message", "Se abrió " + appLabel + ", se escribió la búsqueda y se comprobó que la pantalla siguió accesible.");
            return new JSONObject().put("ok", true).put("result", result);
        }

        if (folder != null && !folder.trim().isEmpty()) {
            Node target = findTextControl(xml, new String[]{folder});
            if (target == null)
                return failure("folder_not_found_on_screen",
                        "Abrí " + appLabel + ", pero no encontré «" + folder + "» entre los controles visibles.");
            tap(target);
            Thread.sleep(900);
            String after = dumpUi();
            if (after == null || after.isEmpty())
                return failure("folder_navigation_not_verifiable", "Se tocó la carpeta, pero no pude verificar la pantalla siguiente.");
            saveScreen(context, packageName, after);
            result.put("action", "open_folder")
                    .put("folder", folder)
                    .put("verified", true)
                    .put("message", "Se abrió " + appLabel + " y se seleccionó «" + folder + "».");
            return new JSONObject().put("ok", true).put("result", result);
        }

        saveScreen(context, packageName, xml);
        result.put("action", "open_app")
                .put("verified", true)
                .put("message", "Se abrió " + appLabel + " y se detectaron " + controls + " controles en pantalla.");
        return new JSONObject().put("ok", true).put("result", result);
    }

    public static JSONObject analyzeCurrentScreen(Context context) throws Exception {
        if (!Shizuku.pingBinder())
            return failure("shizuku_not_running", "Shizuku no está iniciado en la TV.");
        if (Shizuku.checkSelfPermission() != PackageManager.PERMISSION_GRANTED)
            return failure("shizuku_permission_missing", "JG TV Bridge Agent no tiene autorización de Shizuku en la TV.");
        String xml = dumpUi();
        if (xml == null || xml.isEmpty())
            return failure("screen_inspection_unavailable", "No se pudo inspeccionar la pantalla actual.");
        JSONArray nodes = describeNodes(xml);
        String pkg = extractAttribute(xml, "package");
        if (pkg != null) saveScreen(context, pkg, xml);
        JSONObject result = new JSONObject()
                .put("package", pkg == null ? "" : pkg)
                .put("controlCount", nodes.length())
                .put("controls", nodes)
                .put("savedLocally", pkg != null);
        return new JSONObject().put("ok", true).put("result", result);
    }

    private static String extractApp(String original, String lower) {
        int start = lower.indexOf("abre ");
        int offset = 5;
        if (start < 0) { start = lower.indexOf("abrir "); offset = 6; }
        if (start < 0) return "";
        int end = original.length();
        String[] markers = {" y busca ", " busca ", " y entra ", " entra en ",
                " y abre ", " abre la carpeta ", " ve a "};
        for (String marker : markers) {
            int at = lower.indexOf(marker, start + offset);
            if (at >= 0 && at < end) end = at;
        }
        return original.substring(start + offset, end).trim();
    }

    private static String findPackage(Context context, String requested, String fullInstruction) {
        PackageManager manager = context.getPackageManager();
        String wanted = normalize(requested);
        String customPackage = CustomAppNames.packageForName(requested);
        if (customPackage != null) {
            try { manager.getApplicationInfo(customPackage, 0); return customPackage; }
            catch (Exception ignored) { return null; }
        }
        String exact = null;
        String best = null;
        int bestScore = 0;
        boolean tie = false;
        List<ApplicationInfo> installed = manager.getInstalledApplications(0);
        for (ApplicationInfo info : installed) {
            String label;
            try { label = manager.getApplicationLabel(info).toString(); }
            catch (Exception e) { continue; }
            String normalized = normalize(label);
            if (!wanted.isEmpty() && normalized.equals(wanted)) return info.packageName;
            if (!wanted.isEmpty() && normalized.contains(wanted)) {
                if (exact != null) tie = true;
                exact = info.packageName;
                continue;
            }
            if (fullInstruction.contains(normalized) && normalized.length() > bestScore) {
                best = info.packageName;
                bestScore = normalized.length();
                tie = false;
            }
        }
        if (exact != null && !tie) return exact;
        if (best != null) return best;
        if (wanted.isEmpty()) return null;

        String[] words = wanted.split("\\s+");
        for (ApplicationInfo info : installed) {
            String label;
            try { label = normalize(manager.getApplicationLabel(info).toString()); }
            catch (Exception e) { continue; }
            int hits = 0;
            for (String word : words) if (word.length() > 2 && label.contains(word)) hits++;
            int score = words.length == 0 ? 0 : hits * 100 / words.length;
            if (score > bestScore) { bestScore = score; best = info.packageName; tie = false; }
            else if (score == bestScore && score > 0) tie = true;
        }
        return bestScore >= 60 && !tie ? best : null;
    }

    private static String extractAfter(String original, String lower, String[] markers) {
        int start = -1;
        int length = 0;
        for (String marker : markers) {
            int at = lower.indexOf(marker);
            if (at >= 0 && (start < 0 || at < start)) {
                start = at;
                length = marker.length();
            }
        }
        if (start < 0) return null;
        String value = original.substring(start + length).trim();
        return value.isEmpty() ? null : value.replaceAll("^[\\\"']+|[\\\"']+$", "").trim();
    }

    private static String dumpUi() {
        try {
            String output = runShell("uiautomator dump /sdcard/jg_tv_bridge_window.xml >/dev/null 2>&1; cat /sdcard/jg_tv_bridge_window.xml");
            if (output == null || !output.contains("<hierarchy")) return null;
            return output;
        } catch (Exception e) { return null; }
    }

    private static String runShell(String command) throws Exception {
        Method method = Shizuku.class.getDeclaredMethod("newProcess", String[].class, String[].class, String.class);
        method.setAccessible(true);
        Process process = (Process) method.invoke(null,
                new String[]{"/system/bin/sh", "-c", command}, null, null);
        InputStream input = process.getInputStream();
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        byte[] buffer = new byte[4096];
        int read;
        while ((read = input.read(buffer)) != -1) {
            output.write(buffer, 0, read);
            if (output.size() > 1024 * 1024) break;
        }
        process.waitFor();
        return new String(output.toByteArray(), "UTF-8");
    }

    private static void tap(Node node) throws Exception {
        if (node == null) throw new Exception("No se encontró el control.");
        runShell("input tap " + node.centerX + " " + node.centerY);
    }

    private static void typeText(String value) throws Exception {
        String encoded = value.replace(" ", "%s").replace("'", "'\\''");
        runShell("input text '" + encoded + "'");
    }

    private static Node findEditText(String xml) {
        Matcher matcher = Pattern.compile("<node\\b[^>]*>", Pattern.DOTALL).matcher(xml);
        while (matcher.find()) {
            String tag = matcher.group();
            String cls = attr(tag, "class");
            if (cls != null && cls.toLowerCase(Locale.ROOT).contains("edittext")) {
                Node node = parseNode(tag);
                if (node != null) return node;
            }
        }
        return null;
    }

    private static Node findTextControl(String xml, String[] values) {
        Matcher matcher = Pattern.compile("<node\\b[^>]*>", Pattern.DOTALL).matcher(xml);
        while (matcher.find()) {
            String tag = matcher.group();
            String text = attr(tag, "text");
            String desc = attr(tag, "content-desc");
            String joined = normalize((text == null ? "" : text) + " " + (desc == null ? "" : desc));
            boolean wanted = false;
            for (String value : values) {
                String target = normalize(value);
                if (!target.isEmpty() && (joined.equals(target) || joined.contains(target))) {
                    wanted = true;
                    break;
                }
            }
            if (!wanted) continue;
            Node node = parseNode(tag);
            if (node != null) return node;
        }
        return null;
    }

    private static Node parseNode(String tag) {
        String bounds = attr(tag, "bounds");
        if (bounds == null) return null;
        Matcher m = Pattern.compile("\\[(\\d+),(\\d+)\\]\\[(\\d+),(\\d+)\\]").matcher(bounds);
        if (!m.find()) return null;
        int left = Integer.parseInt(m.group(1));
        int top = Integer.parseInt(m.group(2));
        int right = Integer.parseInt(m.group(3));
        int bottom = Integer.parseInt(m.group(4));
        if (right <= left || bottom <= top) return null;
        return new Node((left + right) / 2, (top + bottom) / 2);
    }

    private static int countNodes(String xml) {
        Matcher m = Pattern.compile("<node\\b").matcher(xml);
        int count = 0;
        while (m.find()) count++;
        return count;
    }

    private static JSONArray describeNodes(String xml) throws Exception {
        JSONArray result = new JSONArray();
        Matcher matcher = Pattern.compile("<node\\b[^>]*>", Pattern.DOTALL).matcher(xml);
        while (matcher.find() && result.length() < 100) {
            String tag = matcher.group();
            String text = attr(tag, "text");
            String desc = attr(tag, "content-desc");
            String cls = attr(tag, "class");
            String bounds = attr(tag, "bounds");
            String clickable = attr(tag, "clickable");
            String focusable = attr(tag, "focusable");
            String editable = cls != null && cls.toLowerCase(Locale.ROOT).contains("edittext") ? "true" : "false";
            if ((text == null || text.isEmpty()) && (desc == null || desc.isEmpty()) &&
                    !"true".equals(clickable) && !"true".equals(editable)) continue;
            result.put(new JSONObject()
                    .put("text", text == null ? "" : text)
                    .put("description", desc == null ? "" : desc)
                    .put("class", cls == null ? "" : cls)
                    .put("bounds", bounds == null ? "" : bounds)
                    .put("clickable", "true".equals(clickable))
                    .put("focusable", "true".equals(focusable))
                    .put("editable", "true".equals(editable)));
        }
        return result;
    }

    private static String extractAttribute(String xml, String name) {
        Matcher matcher = Pattern.compile("<node\\b[^>]*>").matcher(xml);
        if (!matcher.find()) return null;
        return attr(matcher.group(), name);
    }

    private static String attr(String tag, String name) {
        Matcher matcher = Pattern.compile("\\b" + Pattern.quote(name) + "=\"([^\"]*)\"").matcher(tag);
        return matcher.find() ? matcher.group(1) : null;
    }

    private static String normalize(String value) {
        return value == null ? "" : java.text.Normalizer.normalize(
                value.toLowerCase(Locale.ROOT), java.text.Normalizer.Form.NFD)
                .replaceAll("\\p{InCombiningDiacriticalMarks}+", "")
                .replaceAll("[^a-z0-9. ]", " ").replaceAll("\\s+", " ").trim();
    }

    private static void saveScreen(Context context, String packageName, String xml) {
        if (xml == null) return;
        String safe = packageName.replaceAll("[^A-Za-z0-9_.]", "_");
        String clipped = xml.length() > 50000 ? xml.substring(0, 50000) : xml;
        context.getSharedPreferences("jg_screen_memory", Context.MODE_PRIVATE)
                .edit().putString(safe, clipped).putLong(safe + "_time", System.currentTimeMillis()).apply();
    }

    private static JSONObject failure(String error, String message) throws Exception {
        return new JSONObject().put("ok", false).put("error", error).put("message", message);
    }

    private static final class Node {
        final int centerX;
        final int centerY;
        Node(int x, int y) { centerX = x; centerY = y; }
    }
}
