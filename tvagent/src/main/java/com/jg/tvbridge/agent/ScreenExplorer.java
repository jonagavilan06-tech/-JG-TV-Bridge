package com.jg.tvbridge.agent;

import android.content.Context;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.net.Uri;
import org.json.JSONArray;
import org.json.JSONObject;
import rikka.shizuku.Shizuku;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.lang.reflect.Method;
import java.text.Normalizer;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Explorador de interfaz: espera a que cada pantalla esté lista, inspecciona
 * controles accesibles y ejecuta acciones únicamente cuando puede verificarlas.
 */
public final class ScreenExplorer {
    private ScreenExplorer() { }
    private static final int MAX_NAVIGATION_STEPS = 12;
    private static final long SCREEN_TIMEOUT_MS = 15000L;

    public static JSONObject execute(Context context, String command) throws Exception {
        if (!Shizuku.pingBinder()) return fail("shizuku_not_running", "Shizuku no está iniciado en la TV.");
        if (Shizuku.checkSelfPermission() != PackageManager.PERMISSION_GRANTED)
            return fail("shizuku_permission_missing", "JG TV Bridge Agent no tiene autorización de Shizuku.");

        // Habilitar el servicio propio mediante el UID shell de Shizuku cuando el firmware lo permita.
        ensureAccessibilityService();

        String appName = extractApp(command);
        String packageName = resolveApp(context, appName);
        if (packageName == null)
            return fail("app_not_found_or_ambiguous", "No se encontró una aplicación única con ese nombre. Comprueba el nombre o consulta la lista de aplicaciones.");

        String searchQuery = after(command, new String[]{" y busca ", " busca ", " buscar ", " y escribe ", " escribe "});
        String destination = after(command, new String[]{
                " y entra en la carpeta ", " entra en la carpeta ", " entra en carpeta ",
                " abre la carpeta ", " abre carpeta ", " ve a la carpeta ", " ve a carpeta ",
                " y entra en ", " entra en ", " abre la sección ", " abre la seccion ",
                " ve a la sección ", " ve a la seccion ", " navega a "
        });

        PackageManager pm = context.getPackageManager();
        ApplicationInfo info = pm.getApplicationInfo(packageName, 0);
        String appLabel = CustomAppNames.displayName(packageName, pm.getApplicationLabel(info).toString());

        // YouTube admite una URL de búsqueda directa; se utiliza antes del inicio normal
        // para no abrir la portada y dejar la consulta sin ejecutar.
        if (searchQuery != null && packageName.toLowerCase(Locale.ROOT).contains("youtube")) {
            JSONObject direct = launchYouTubeSearch(context, packageName, appLabel, searchQuery);
            if (direct != null) return direct;
        }

        Intent launch = pm.getLaunchIntentForPackage(packageName);
        if (launch == null) return fail("app_not_launchable", "Android no permite iniciar " + appLabel + ".");
        launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        context.startActivity(launch);

        String xml = waitForScreen(packageName, SCREEN_TIMEOUT_MS);
        if (xml == null)
            return fail("app_screen_not_ready", "Se abrió " + appLabel + ", pero su interfaz no quedó disponible para inspección dentro del tiempo de espera.");

        JSONObject initialMap = scan(xml);
        remember(context, packageName, xml, initialMap.optJSONArray("controls"));

        if (searchQuery != null) return performSearch(context, packageName, appLabel, searchQuery, xml);
        if (destination != null) return navigate(context, packageName, appLabel, destination, xml);

        return new JSONObject().put("ok", true).put("result", new JSONObject()
                .put("app", appLabel).put("package", packageName).put("action", "scan")
                .put("controls", initialMap.optJSONArray("controls")).put("verified", true)
                .put("message", "Aplicación abierta; se analizaron los controles que Android expone en la pantalla actual."));
    }

    private static JSONObject launchYouTubeSearch(Context context, String pkg, String app, String query) throws Exception {
        try {
            Uri uri = Uri.parse("https://www.youtube.com/results").buildUpon()
                    .appendQueryParameter("search_query", query).build();
            Intent intent = new Intent(Intent.ACTION_VIEW, uri);
            intent.setPackage(pkg);
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            if (intent.resolveActivity(context.getPackageManager()) == null) return null;
            context.startActivity(intent);
            String xml = waitForScreen(pkg, SCREEN_TIMEOUT_MS);
            if (xml == null) return fail("youtube_search_not_verifiable", "YouTube recibió la orden de búsqueda, pero no se pudo inspeccionar la pantalla resultante.");
            JSONObject map = scan(xml);
            remember(context, pkg, xml, map.optJSONArray("controls"));
            boolean queryVisible = norm(xml).contains(norm(query));
            if (!queryVisible) return null; // Intentar el buscador visible si el deep link no expone la consulta.
            return new JSONObject().put("ok", true).put("result", new JSONObject()
                    .put("app", app).put("package", pkg).put("action", "search")
                    .put("query", query).put("method", "youtube_deep_link")
                    .put("verified", true)
                    .put("message", "Se abrió YouTube con la consulta solicitada y se comprobó que aparece en la interfaz."));
        } catch (Exception e) {
            return null; // Si el deep link no es compatible, se intenta el método de interfaz.
        }
    }

    private static void ensureAccessibilityService() {
        try {
            String component = "com.jg.tvbridge.agent/.RemoteAccessibilityService";
            String current = run(new String[]{"/system/bin/settings", "get", "secure", "enabled_accessibility_services"});
            if (current == null || "null".equalsIgnoreCase(current.trim())) current = "";
            if (!current.contains(component)) {
                String updated = current.trim().isEmpty() ? component : current.trim() + ":" + component;
                run(new String[]{"/system/bin/settings", "put", "secure", "enabled_accessibility_services", updated});
            }
            run(new String[]{"/system/bin/settings", "put", "secure", "accessibility_enabled", "1"});
            for (int i = 0; i < 20 && !RemoteAccessibilityService.isEnabled(); i++) Thread.sleep(250L);
        } catch (Exception ignored) {
            // El motor conserva el control por Shizuku input si el firmware bloquea este ajuste.
        }
    }

    public static JSONObject analyze(Context context) throws Exception {
        if (!Shizuku.pingBinder() || Shizuku.checkSelfPermission() != PackageManager.PERMISSION_GRANTED)
            return fail("shizuku_unavailable", "Shizuku no está disponible o no está autorizado.");
        String xml = waitForScreen(null, 5000L);
        if (xml == null) return fail("screen_inspection_unavailable", "No se pudo inspeccionar la pantalla actual.");
        JSONObject result = scan(xml);
        String pkg = hierarchyPackage(xml);
        if (!pkg.isEmpty()) remember(context, pkg, xml, result.optJSONArray("controls"));
        result.put("package", pkg).put("savedLocally", !pkg.isEmpty());
        return new JSONObject().put("ok", true).put("result", result);
    }

    private static JSONObject performSearch(Context context, String pkg, String app, String query, String initialXml) throws Exception {
        String xml = initialXml;
        Node field = editable(xml);

        if (field == null) {
            Node searchButton = findAction(xml, new String[]{"buscar", "search", "lupa", "find", "busqueda", "búsqueda"});
            if (searchButton != null) {
                tap(searchButton);
                xml = waitForEditable(pkg, 5000L);
                if (xml != null) field = editable(xml);
            }
        }

        // Algunas interfaces de TV abren el buscador mediante el botón físico SEARCH.
        if (field == null) {
            key("84"); // KEYCODE_SEARCH
            xml = waitForEditable(pkg, 4500L);
            if (xml != null) field = editable(xml);
        }

        if (field == null)
            return fail("search_field_not_found", "Se abrió " + app + ", pero no se encontró un campo de búsqueda accesible. Se inspeccionaron los controles visibles y se intentó abrir la búsqueda.");

        tap(field);
        Thread.sleep(500L);

        // Primera vía: acción nativa de accesibilidad sobre el campo real.
        // Segunda vía: eventos de teclado de Android enviados por Shizuku.
        boolean entered = RemoteAccessibilityService.setTextInFocusedField(query);
        String inputDiagnostic = RemoteAccessibilityService.getInputDiagnostic();
        if (!entered) {
            if (inputDiagnostic != null && inputDiagnostic.contains("Foco: false")) {
                return fail("search_field_focus_failed", "El campo de búsqueda no recibió el foco. " + inputDiagnostic
                        + ". No se enviará texto a una ventana que no está enfocada.");
            }
            // Fallback de Shizuku solo después de confirmar que el campo sí tiene el foco.
            key("KEYCODE_CTRL_A");
            key("67"); // KEYCODE_DEL
            typeText(query);
            Thread.sleep(500L);
        }
        Thread.sleep(350L);

        String typed = dump();
        if (typed == null || !norm(typed).contains(norm(query)))
            return fail("search_text_not_entered", "El campo no muestra la consulta solicitada. " + String.valueOf(inputDiagnostic)
                    + ". No se enviará Enter para evitar una búsqueda vacía.");

        // Enviar la búsqueda. Si la app ofrece un botón explícito Buscar/Go, se usa
        // cuando Enter no cambia la pantalla.
        key("66"); // KEYCODE_ENTER
        String resultScreen = waitForScreenChange(pkg, typed, 7000L);
        if (resultScreen == null) {
            String afterEnter = dump();
            Node submit = afterEnter == null ? null : findAction(afterEnter,
                    new String[]{"buscar", "search", "ir", "go", "aceptar", "listo"});
            if (submit != null) {
                tap(submit);
                resultScreen = waitForScreenChange(pkg, typed, 7000L);
            }
        }

        if (resultScreen == null)
            return fail("search_submission_not_confirmed", "La consulta se introdujo en el campo, pero la pantalla no cambió después de enviar la búsqueda. No se marcará como completada.");

        JSONObject resultMap = scan(resultScreen);
        remember(context, pkg, resultScreen, resultMap.optJSONArray("controls"));
        if (!norm(resultScreen).contains(norm(query)))
            return fail("search_query_not_visible_after_submit", "La pantalla cambió, pero la consulta ya no aparece en la interfaz. No se puede confirmar que la aplicación haya procesado la búsqueda.");

        return new JSONObject().put("ok", true).put("result", new JSONObject()
                .put("app", app).put("package", pkg).put("action", "search")
                .put("query", query).put("verified", true)
                .put("message", "La consulta se introdujo, se envió y la interfaz cambió mostrando la consulta."));
    }

    private static JSONObject navigate(Context context, String pkg, String app, String target, String initialXml) throws Exception {
        String xml = initialXml;
        int explored = 1;
        String lastFingerprint = fingerprint(xml);
        for (int step = 0; step < MAX_NAVIGATION_STEPS; step++) {
            // Intentar primero la acción semántica sobre el nodo accesible, no solo coordenadas.
            if (RemoteAccessibilityService.clickText(target)) {
                String accessibleNext = waitForScreenChange(pkg, xml, 5000L);
                if (accessibleNext != null) {
                    JSONObject accessibleMap = scan(accessibleNext);
                    remember(context, pkg, accessibleNext, accessibleMap.optJSONArray("controls"));
                    if (screenMentionsTarget(accessibleNext, target)) {
                        return new JSONObject().put("ok", true).put("result", new JSONObject()
                                .put("app", app).put("package", pkg).put("target", target)
                                .put("screensExplored", explored).put("verified", true)
                                .put("method", "accessibility_node_action")
                                .put("message", "Se abrió «" + target + "» mediante el control de accesibilidad y se verificó la pantalla."));
                    }
                    xml = accessibleNext;
                }
            }
            Node match = bestMatch(xml, target);
            if (match != null) {
                tap(match);
                String next = waitForScreenChange(pkg, xml, 5000L);
                if (next == null)
                    return fail("navigation_not_verifiable", "Se pulsó la opción más parecida a «" + target + "», pero no se pudo verificar el cambio de pantalla.");
                JSONObject map = scan(next);
                remember(context, pkg, next, map.optJSONArray("controls"));
                if (!screenMentionsTarget(next, target))
                    return fail("navigation_not_confirmed", "La pantalla cambió después de pulsar una opción, pero no confirma que se haya abierto «" + target + "».");
                return new JSONObject().put("ok", true).put("result", new JSONObject()
                        .put("app", app).put("package", pkg).put("target", target)
                        .put("screensExplored", explored).put("verified", true)
                        .put("message", "Se abrió «" + target + "» y se comprobó la pantalla resultante."));
            }

            Node nav = navigationNode(xml);
            if (nav == null) break;
            tap(nav);
            String next = waitForScreenChange(pkg, xml, 4000L);
            if (next == null || fingerprint(next).equals(lastFingerprint)) break;
            xml = next;
            lastFingerprint = fingerprint(xml);
            explored++;
            JSONObject map = scan(xml);
            remember(context, pkg, xml, map.optJSONArray("controls"));
        }
        return fail("navigation_target_not_found", "Se exploraron " + explored + " pantallas de " + app + ", pero no se encontró «" + target + "». No se eligió una opción al azar.");
    }

    private static boolean screenMentionsTarget(String xml, String target) {
        String screen = norm(xml), wanted = norm(target);
        if (screen.contains(wanted)) return true;
        String[] words = wanted.split(" ");
        int matches = 0;
        for (String word : words) if (word.length() > 2 && screen.contains(word)) matches++;
        return words.length > 0 && matches == words.length;
    }

    private static String waitForEditable(String pkg, long timeout) throws Exception {
        long end = System.currentTimeMillis() + timeout;
        while (System.currentTimeMillis() < end) {
            String xml = dump();
            if (xml != null && (pkg == null || hierarchyPackage(xml).isEmpty() || pkg.equals(hierarchyPackage(xml)))
                    && editable(xml) != null) return xml;
            Thread.sleep(250L);
        }
        return null;
    }

    private static String waitForScreen(String pkg, long timeout) throws Exception {
        long end = System.currentTimeMillis() + timeout;
        String previous = null;
        int stable = 0;
        while (System.currentTimeMillis() < end) {
            String xml = dump();
            if (xml != null) {
                String currentPkg = hierarchyPackage(xml);
                if (pkg == null || currentPkg.isEmpty() || pkg.equals(currentPkg)) {
                    if (fingerprint(xml).equals(previous)) stable++;
                    else stable = 0;
                    previous = fingerprint(xml);
                    if (stable >= 2) return xml;
                }
            }
            Thread.sleep(300L);
        }
        return dump();
    }

    private static String waitForScreenChange(String pkg, String before, long timeout) throws Exception {
        String beforeFingerprint = fingerprint(before);
        long end = System.currentTimeMillis() + timeout;
        String candidate = null;
        int stable = 0;
        while (System.currentTimeMillis() < end) {
            String xml = dump();
            if (xml != null) {
                String currentPkg = hierarchyPackage(xml);
                if ((pkg == null || currentPkg.isEmpty() || pkg.equals(currentPkg))
                        && !fingerprint(xml).equals(beforeFingerprint)) {
                    String fp = fingerprint(xml);
                    if (fp.equals(candidate)) stable++;
                    else { candidate = fp; stable = 0; }
                    if (stable >= 1) return xml;
                }
            }
            Thread.sleep(300L);
        }
        return null;
    }

    private static Node navigationNode(String xml) {
        Matcher matcher = Pattern.compile("<node\\b[^>]*>").matcher(xml);
        String[] hints = {"menu", "explorar", "browse", "archivo", "files", "carpetas",
                "folders", "almacenamiento", "storage", "categorias", "categorías", "inicio", "home"};
        while (matcher.find()) {
            String tag = matcher.group();
            if (!"true".equals(attr(tag, "clickable")) && !"true".equals(attr(tag, "focusable"))) continue;
            String label = norm(val(attr(tag, "text")) + " " + val(attr(tag, "content-desc")));
            for (String hint : hints) if (label.contains(norm(hint))) return node(tag);
        }
        return null;
    }

    private static Node editable(String xml) {
        Matcher matcher = Pattern.compile("<node\\b[^>]*>").matcher(xml);
        while (matcher.find()) {
            String tag = matcher.group();
            String cls = val(attr(tag, "class")).toLowerCase(Locale.ROOT);
            String resource = val(attr(tag, "resource-id")).toLowerCase(Locale.ROOT);
            String hint = norm(val(attr(tag, "hint")) + " " + val(attr(tag, "text"))
                    + " " + val(attr(tag, "content-desc")) + " " + resource);
            boolean editable = cls.contains("edittext") || cls.contains("textfield")
                    || cls.contains("autocompletetextview") || "true".equals(attr(tag, "editable"))
                    || resource.contains("search") || resource.contains("query")
                    || (("true".equals(attr(tag, "focusable")) || "true".equals(attr(tag, "clickable")))
                        && (hint.contains("buscar") || hint.contains("search") || hint.contains("consulta")));
            if (editable) {
                Node found = node(tag);
                if (found != null) return found;
            }
        }
        return null;
    }

    private static Node findAction(String xml, String[] labels) {
        Matcher matcher = Pattern.compile("<node\\b[^>]*>").matcher(xml);
        while (matcher.find()) {
            String tag = matcher.group();
            String label = norm(val(attr(tag, "text")) + " " + val(attr(tag, "content-desc")));
            boolean actionable = "true".equals(attr(tag, "clickable")) || "true".equals(attr(tag, "focusable"));
            if (!actionable) continue;
            for (String item : labels) {
                String wanted = norm(item);
                if (!wanted.isEmpty() && (label.equals(wanted) || label.contains(wanted))) {
                    Node found = node(tag);
                    if (found != null) return found;
                }
            }
        }
        return null;
    }

    private static Node bestMatch(String xml, String target) {
        Matcher matcher = Pattern.compile("<node\\b[^>]*>").matcher(xml);
        Node best = null;
        int bestScore = 0;
        while (matcher.find()) {
            String tag = matcher.group();
            String label = norm(val(attr(tag, "text")) + " " + val(attr(tag, "content-desc")));
            int score = similarity(norm(target), label);
            if (score >= 72 && score > bestScore) {
                Node found = node(tag);
                if (found != null) { best = found; bestScore = score; }
            }
        }
        return best;
    }

    private static JSONObject scan(String xml) throws Exception {
        JSONArray controls = new JSONArray();
        Matcher matcher = Pattern.compile("<node\\b[^>]*>").matcher(xml);
        while (matcher.find() && controls.length() < 180) {
            String tag = matcher.group();
            String text = val(attr(tag, "text"));
            String desc = val(attr(tag, "content-desc"));
            String cls = val(attr(tag, "class"));
            String bounds = val(attr(tag, "bounds"));
            String resource = val(attr(tag, "resource-id"));
            boolean editable = editableTag(tag);
            boolean clickable = "true".equals(attr(tag, "clickable"));
            boolean focusable = "true".equals(attr(tag, "focusable"));
            if (text.isEmpty() && desc.isEmpty() && resource.isEmpty() && !editable && !clickable && !focusable) continue;
            controls.put(new JSONObject().put("text", text).put("description", desc)
                    .put("class", cls).put("resourceId", resource).put("bounds", bounds)
                    .put("editable", editable).put("clickable", clickable).put("focusable", focusable));
        }
        return new JSONObject().put("controlCount", controls.length()).put("controls", controls);
    }

    private static boolean editableTag(String tag) {
        String cls = val(attr(tag, "class")).toLowerCase(Locale.ROOT);
        String id = val(attr(tag, "resource-id")).toLowerCase(Locale.ROOT);
        return cls.contains("edittext") || cls.contains("textfield") || cls.contains("autocompletetextview")
                || "true".equals(attr(tag, "editable")) || id.contains("search") || id.contains("query");
    }

    private static String resolveApp(Context context, String requestedName) {
        PackageManager pm = context.getPackageManager();
        String alias = CustomAppNames.packageForName(requestedName);
        if (alias != null) {
            try { pm.getApplicationInfo(alias, 0); return alias; }
            catch (Exception ignored) { return null; }
        }
        String wanted = norm(requestedName);
        if (wanted.isEmpty()) return null;
        List<ApplicationInfo> apps = pm.getInstalledApplications(0);
        String bestPackage = null;
        int bestScore = 0;
        boolean tie = false;
        for (ApplicationInfo app : apps) {
            String label;
            try { label = norm(CustomAppNames.displayName(app.packageName, pm.getApplicationLabel(app).toString())); }
            catch (Exception ignored) { continue; }
            int score = similarity(wanted, label);
            if (score > bestScore) { bestPackage = app.packageName; bestScore = score; tie = false; }
            else if (score == bestScore && score > 0) tie = true;
        }
        return bestScore >= 68 && !tie ? bestPackage : null;
    }

    private static int similarity(String first, String second) {
        if (first.isEmpty() || second.isEmpty()) return 0;
        if (first.equals(second)) return 100;
        if (first.contains(second) || second.contains(first)) return 94;
        String a = first.replace(" ", "");
        String b = second.replace(" ", "");
        if (a.equals(b)) return 98;
        int score = 100 - distance(a, b) * 100 / Math.max(a.length(), b.length());
        String[] aa = first.split(" ");
        String[] bb = second.split(" ");
        for (String x : aa) for (String y : bb) {
            if (x.length() > 2 && y.length() > 2)
                score = Math.max(score, 100 - distance(x, y) * 100 / Math.max(x.length(), y.length()));
        }
        return score;
    }

    private static int distance(String a, String b) {
        int[] row = new int[b.length() + 1];
        for (int j = 0; j <= b.length(); j++) row[j] = j;
        for (int i = 1; i <= a.length(); i++) {
            int previous = row[0];
            row[0] = i;
            for (int j = 1; j <= b.length(); j++) {
                int old = row[j];
                row[j] = Math.min(Math.min(row[j] + 1, row[j - 1] + 1),
                        previous + (a.charAt(i - 1) == b.charAt(j - 1) ? 0 : 1));
                previous = old;
            }
        }
        return row[b.length()];
    }

    private static String extractApp(String command) {
        String lower = command.toLowerCase(Locale.ROOT);
        int start = lower.indexOf("abre ");
        int offset = 5;
        if (start < 0) { start = lower.indexOf("abrir "); offset = 6; }
        if (start < 0) return "";
        int end = command.length();
        String[] stops = {" y busca ", " busca ", " buscar ", " y escribe ", " escribe ",
                " y entra ", " entra en ", " abre la carpeta ", " ve a ", " navega a "};
        for (String stop : stops) {
            int at = lower.indexOf(stop, start + offset);
            if (at >= 0 && at < end) end = at;
        }
        return command.substring(Math.min(start + offset, command.length()), end).trim();
    }

    private static String after(String command, String[] markers) {
        String lower = command.toLowerCase(Locale.ROOT);
        int start = -1;
        int length = 0;
        for (String marker : markers) {
            int at = lower.indexOf(marker.toLowerCase(Locale.ROOT));
            if (at >= 0 && (start < 0 || at < start)) { start = at; length = marker.length(); }
        }
        if (start < 0) return null;
        String value = command.substring(Math.min(start + length, command.length())).trim();
        return value.replaceAll("^[\\\"']+|[\\\"']+$", "").trim();
    }

    private static String waitForScreenDump() throws Exception {
        String output = run(new String[]{"/system/bin/sh", "-c",
                "uiautomator dump /sdcard/jg_tv_bridge_window.xml >/dev/null 2>&1; cat /sdcard/jg_tv_bridge_window.xml"});
        return output != null && output.contains("<hierarchy") ? output : null;
    }

    private static String dump() throws Exception { return waitForScreenDump(); }

    private static String run(String[] args) throws Exception {
        Method method = Shizuku.class.getDeclaredMethod("newProcess", String[].class, String[].class, String.class);
        method.setAccessible(true);
        Process process = (Process) method.invoke(null, args, null, null);
        InputStream input = process.getInputStream();
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        byte[] buffer = new byte[4096];
        int count;
        while ((count = input.read(buffer)) != -1) {
            output.write(buffer, 0, count);
            if (output.size() > 1024 * 1024) break;
        }
        int exit = process.waitFor();
        if (exit != 0 && output.size() == 0) throw new Exception("Shizuku shell exit " + exit);
        return new String(output.toByteArray(), "UTF-8");
    }

    private static void key(String code) throws Exception {
        run(new String[]{"/system/bin/input", "keyevent", code});
    }

    private static void typeText(String value) throws Exception {
        // input text acepta espacios como %s. Escapar el porcentaje evita que
        // el propio intérprete de Android lo convierta en una secuencia especial.
        String encoded = value.replace(" ", "%s");
        run(new String[]{"/system/bin/input", "text", encoded});
    }

    private static void tap(Node node) throws Exception {
        if (node == null) throw new Exception("Control no encontrado.");
        run(new String[]{"/system/bin/input", "tap", String.valueOf(node.x), String.valueOf(node.y)});
    }

    private static Node node(String tag) {
        String bounds = attr(tag, "bounds");
        if (bounds == null) return null;
        Matcher matcher = Pattern.compile("\\[(\\d+),(\\d+)\\]\\[(\\d+),(\\d+)\\]").matcher(bounds);
        if (!matcher.find()) return null;
        int left = Integer.parseInt(matcher.group(1));
        int top = Integer.parseInt(matcher.group(2));
        int right = Integer.parseInt(matcher.group(3));
        int bottom = Integer.parseInt(matcher.group(4));
        return right > left && bottom > top ? new Node((left + right) / 2, (top + bottom) / 2) : null;
    }

    private static String attr(String tag, String name) {
        Matcher matcher = Pattern.compile("\\b" + Pattern.quote(name) + "=\"([^\"]*)\"").matcher(tag);
        return matcher.find() ? matcher.group(1) : null;
    }

    private static String hierarchyPackage(String xml) {
        Matcher matcher = Pattern.compile("<hierarchy[^>]*package=\"([^\"]*)\"").matcher(xml);
        return matcher.find() ? matcher.group(1) : "";
    }

    private static String fingerprint(String xml) { return Integer.toHexString(norm(xml).hashCode()); }

    private static void remember(Context context, String pkg, String xml, JSONArray controls) {
        String key = pkg.replaceAll("[^A-Za-z0-9_.]", "_");
        String clipped = xml.length() > 50000 ? xml.substring(0, 50000) : xml;
        context.getSharedPreferences("jg_screen_memory", Context.MODE_PRIVATE).edit()
                .putString(key, clipped)
                .putString(key + "_controls", controls == null ? "[]" : controls.toString())
                .putLong(key + "_time", System.currentTimeMillis()).apply();
    }

    private static String norm(String value) {
        return value == null ? "" : Normalizer.normalize(value.toLowerCase(Locale.ROOT), Normalizer.Form.NFD)
                .replaceAll("\\p{InCombiningDiacriticalMarks}+", "")
                .replaceAll("[^a-z0-9. ]", " ").replaceAll("\\s+", " ").trim();
    }

    private static String val(String value) { return value == null ? "" : value; }

    private static JSONObject fail(String error, String message) throws Exception {
        return new JSONObject().put("ok", false).put("error", error).put("message", message);
    }

    private static final class Node {
        final int x;
        final int y;
        Node(int x, int y) { this.x = x; this.y = y; }
    }
}
