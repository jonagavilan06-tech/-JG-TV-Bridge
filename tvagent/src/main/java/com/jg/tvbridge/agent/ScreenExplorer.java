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
import java.text.Normalizer;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Discovers the current app's exposed controls and navigates only through visible UI nodes. */
public final class ScreenExplorer {
    private ScreenExplorer() { }
    private static final int MAX_STEPS = 12;

    public static JSONObject execute(Context c, String command) throws Exception {
        if (!Shizuku.pingBinder()) return fail("shizuku_not_running", "Shizuku no está iniciado en la TV.");
        if (Shizuku.checkSelfPermission() != PackageManager.PERMISSION_GRANTED)
            return fail("shizuku_permission_missing", "JG TV Bridge Agent no tiene autorización de Shizuku.");

        String appName = extractApp(command);
        String pkg = resolveApp(c, appName);
        if (pkg == null) return fail("app_not_found_or_ambiguous", "No se encontró una aplicación única con ese nombre, incluso buscando coincidencias aproximadas.");

        PackageManager pm = c.getPackageManager();
        ApplicationInfo ai = pm.getApplicationInfo(pkg, 0);
        String label = CustomAppNames.displayName(pkg, pm.getApplicationLabel(ai).toString());
        Intent launch = pm.getLaunchIntentForPackage(pkg);
        if (launch == null) return fail("app_not_launchable", "Android no permite iniciar " + label + ".");
        launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        c.startActivity(launch);
        Thread.sleep(1800);

        String search = after(command, new String[]{" y busca ", " busca ", " buscar ", " y escribe ", " escribe "});
        String target = after(command, new String[]{" y entra en la carpeta ", " entra en la carpeta ",
                " entra en carpeta ", " abre la carpeta ", " abre carpeta ", " ve a la carpeta ",
                " ve a carpeta ", " y entra en ", " entra en ", " abre la sección ", " abre la seccion ",
                " ve a la sección ", " ve a la seccion ", " navega a "});

        String xml = dump();
        if (xml == null) return fail("screen_inspection_unavailable",
                "La aplicación se abrió, pero no se pudo leer su interfaz. Puede usar una pantalla no accesible para uiautomator.");
        JSONObject map = scan(xml);
        remember(c, pkg, xml, map.optJSONArray("controls"));

        if (search != null) return search(c, pkg, label, search, xml);
        if (target != null) return navigate(c, pkg, label, target, xml);

        return new JSONObject().put("ok", true).put("result", new JSONObject()
                .put("app", label).put("package", pkg).put("action", "scan")
                .put("controls", map.optJSONArray("controls")).put("verified", true)
                .put("message", "Aplicación abierta; se analizaron los controles que Android expone en esta pantalla."));
    }

    public static JSONObject analyze(Context c) throws Exception {
        if (!Shizuku.pingBinder() || Shizuku.checkSelfPermission() != PackageManager.PERMISSION_GRANTED)
            return fail("shizuku_unavailable", "Shizuku no está disponible o no está autorizado.");
        String xml = dump();
        if (xml == null) return fail("screen_inspection_unavailable", "No se pudo inspeccionar la pantalla actual.");
        JSONObject result = scan(xml);
        String pkg = hierarchyPackage(xml);
        if (!pkg.isEmpty()) remember(c, pkg, xml, result.optJSONArray("controls"));
        result.put("package", pkg).put("savedLocally", !pkg.isEmpty());
        return new JSONObject().put("ok", true).put("result", result);
    }

    private static JSONObject search(Context c, String pkg, String app, String query, String xml) throws Exception {
        Node field = editable(xml);
        if (field == null) {
            Node trigger = findLabel(xml, new String[]{"buscar", "search", "lupa", "find", "busqueda"});
            if (trigger != null) { tap(trigger); Thread.sleep(650); xml = dump(); if (xml != null) field = editable(xml); }
        }
        if (field == null) return fail("search_field_not_found",
                "Se abrió " + app + ", pero no se encontró un buscador accesible tras explorar la pantalla y sus controles de búsqueda.");
        tap(field);
        Thread.sleep(250);
        run(new String[]{"/system/bin/input", "keyevent", "KEYCODE_CTRL_A"});
        String encoded = query.replace("%", "%25").replace(" ", "%s")
                ;
        run(new String[]{"/system/bin/input", "text", encoded});
        Thread.sleep(300);
        run(new String[]{"/system/bin/input", "keyevent", "66"});
        Thread.sleep(1300);
        String after = dump();
        if (after == null) return fail("search_result_not_verifiable", "Se escribió el texto, pero no se pudo comprobar la pantalla posterior.");
        JSONObject map = scan(after);
        remember(c, pkg, after, map.optJSONArray("controls"));
        if (!norm(after).contains(norm(query)) || map.optInt("controlCount") == 0)
            return fail("search_not_confirmed", "El texto no aparece en una pantalla verificable. La búsqueda no se marcará como completada.");
        return new JSONObject().put("ok", true).put("result", new JSONObject()
                .put("app", app).put("package", pkg).put("action", "search").put("query", query)
                .put("verified", true).put("message", "El texto de búsqueda aparece en la interfaz y la pantalla volvió a ser inspeccionable."));
    }

    private static JSONObject navigate(Context c, String pkg, String app, String target, String xml) throws Exception {
        int explored = 1;
        String last = fingerprint(xml);
        for (int i = 0; i < MAX_STEPS; i++) {
            Node match = bestMatch(xml, target);
            if (match != null) {
                tap(match);
                Thread.sleep(850);
                String after = dump();
                if (after == null) return fail("navigation_not_verifiable", "Se pulsó la opción, pero no se pudo inspeccionar la pantalla siguiente.");
                JSONObject map = scan(after);
                remember(c, pkg, after, map.optJSONArray("controls"));
                if (!norm(after).contains(norm(target)))
                    return fail("navigation_not_confirmed", "Se pulsó la opción más parecida a «" + target + "», pero la pantalla siguiente no confirma la navegación.");
                return new JSONObject().put("ok", true).put("result", new JSONObject()
                        .put("app", app).put("package", pkg).put("target", target)
                        .put("screensExplored", explored).put("verified", true)
                        .put("message", "Se abrió «" + target + "» y se comprobó la pantalla resultante."));
            }
            Node nav = navigationNode(xml);
            if (nav == null) break;
            tap(nav);
            Thread.sleep(600);
            String next = dump();
            if (next == null || fingerprint(next).equals(last)) break;
            xml = next; last = fingerprint(xml); explored++;
            JSONObject map = scan(xml); remember(c, pkg, xml, map.optJSONArray("controls"));
        }
        return fail("navigation_target_not_found", "Se exploraron " + explored + " pantallas de " + app + ", pero no se encontró «" + target + "». No se eligió una opción al azar.");
    }

    private static Node navigationNode(String xml) {
        Matcher m = Pattern.compile("<node\\b[^>]*>").matcher(xml);
        String[] hints = {"menu", "explorar", "browse", "archivo", "files", "carpetas",
                "folders", "almacenamiento", "storage", "categorias", "categorías", "inicio", "home"};
        while (m.find()) {
            String tag = m.group();
            if (!"true".equals(attr(tag, "clickable")) && !"true".equals(attr(tag, "focusable"))) continue;
            String label = norm(val(attr(tag, "text")) + " " + val(attr(tag, "content-desc")));
            for (String hint : hints) if (label.contains(norm(hint))) return node(tag);
        }
        return null;
    }

    private static Node editable(String xml) {
        Matcher m = Pattern.compile("<node\\b[^>]*>").matcher(xml);
        while (m.find()) {
            String tag = m.group(), cls = val(attr(tag, "class")).toLowerCase(Locale.ROOT);
            if (cls.contains("edittext") || cls.contains("textfield") ||
                    cls.contains("autocompletetextview") || "true".equals(attr(tag, "editable"))) {
                Node n = node(tag); if (n != null) return n;
            }
        }
        return null;
    }

    private static Node findLabel(String xml, String[] labels) {
        Matcher m = Pattern.compile("<node\\b[^>]*>").matcher(xml);
        while (m.find()) {
            String tag = m.group();
            String label = norm(val(attr(tag, "text")) + " " + val(attr(tag, "content-desc")));
            for (String item : labels) if (label.contains(norm(item))) { Node n = node(tag); if (n != null) return n; }
        }
        return null;
    }

    private static Node bestMatch(String xml, String target) {
        Matcher m = Pattern.compile("<node\\b[^>]*>").matcher(xml);
        Node best = null; int score = 0;
        while (m.find()) {
            String tag = m.group();
            String label = norm(val(attr(tag, "text")) + " " + val(attr(tag, "content-desc")));
            int s = similarity(norm(target), label);
            if (s >= 72 && s > score) { Node n = node(tag); if (n != null) { best = n; score = s; } }
        }
        return best;
    }

    private static JSONObject scan(String xml) throws Exception {
        JSONArray nodes = new JSONArray();
        Matcher m = Pattern.compile("<node\\b[^>]*>").matcher(xml);
        while (m.find() && nodes.length() < 180) {
            String tag = m.group(), text = val(attr(tag, "text")), desc = val(attr(tag, "content-desc"));
            String cls = val(attr(tag, "class")), bounds = val(attr(tag, "bounds"));
            boolean editable = cls.toLowerCase(Locale.ROOT).contains("edittext") ||
                    cls.toLowerCase(Locale.ROOT).contains("textfield") || "true".equals(attr(tag, "editable"));
            boolean clickable = "true".equals(attr(tag, "clickable"));
            boolean focusable = "true".equals(attr(tag, "focusable"));
            if (text.isEmpty() && desc.isEmpty() && !editable && !clickable && !focusable) continue;
            nodes.put(new JSONObject().put("text", text).put("description", desc).put("class", cls)
                    .put("bounds", bounds).put("editable", editable).put("clickable", clickable)
                    .put("focusable", focusable));
        }
        return new JSONObject().put("controlCount", nodes.length()).put("controls", nodes);
    }

    private static String resolveApp(Context c, String name) {
        PackageManager pm = c.getPackageManager();
        String alias = CustomAppNames.packageForName(name);
        if (alias != null) { try { pm.getApplicationInfo(alias, 0); return alias; } catch (Exception e) { return null; } }
        String wanted = norm(name); if (wanted.isEmpty()) return null;
        List<ApplicationInfo> apps = pm.getInstalledApplications(0);
        String best = null; int bestScore = 0; boolean tie = false;
        for (ApplicationInfo ai : apps) {
            String label;
            try { label = norm(CustomAppNames.displayName(ai.packageName, pm.getApplicationLabel(ai).toString())); }
            catch (Exception e) { continue; }
            int score = similarity(wanted, label);
            if (score > bestScore) { best = ai.packageName; bestScore = score; tie = false; }
            else if (score == bestScore && score > 0) tie = true;
        }
        return bestScore >= 68 && !tie ? best : null;
    }

    private static int similarity(String a, String b) {
        if (a.isEmpty() || b.isEmpty()) return 0;
        if (a.equals(b)) return 100;
        if (a.contains(b) || b.contains(a)) return 94;
        String compactA = a.replace(" ", ""), compactB = b.replace(" ", "");
        if (compactA.equals(compactB)) return 98;
        int compactScore = 100 - distance(compactA, compactB) * 100 / Math.max(compactA.length(), compactB.length());
        String[] aa = a.split(" "), bb = b.split(" "); int best = compactScore;
        for (String x : aa) for (String y : bb) if (x.length() > 2 && y.length() > 2) {
            int d = distance(x, y); best = Math.max(best, 100 - d * 100 / Math.max(x.length(), y.length()));
        }
        return best;
    }

    private static int distance(String a, String b) {
        int[] row = new int[b.length() + 1];
        for (int j=0;j<=b.length();j++) row[j]=j;
        for (int i=1;i<=a.length();i++) { int prev=row[0]; row[0]=i;
            for (int j=1;j<=b.length();j++) { int old=row[j];
                row[j]=Math.min(Math.min(row[j]+1,row[j-1]+1),prev+(a.charAt(i-1)==b.charAt(j-1)?0:1)); prev=old; } }
        return row[b.length()];
    }

    private static String extractApp(String command) {
        String n = command.toLowerCase(Locale.ROOT); int at=n.indexOf("abre "); int off=5;
        if(at<0){at=n.indexOf("abrir ");off=6;} if(at<0)return "";
        int end=command.length();
        String[] stops={" y busca "," busca "," buscar "," y escribe "," escribe "," y entra "," entra en "," abre la carpeta "," ve a "," navega a "};
        for(String stop:stops){int p=n.indexOf(stop,at+off);if(p>=0&&p<end)end=p;}
        return command.substring(Math.min(at+off,command.length()),end).trim();
    }
    private static String after(String command,String[] markers) {
        String n=command.toLowerCase(Locale.ROOT); int at=-1,len=0;
        for(String marker:markers){int p=n.indexOf(marker.toLowerCase(Locale.ROOT));if(p>=0&&(at<0||p<at)){at=p;len=marker.length();}}
        if(at<0)return null;
        String value=command.substring(Math.min(at+len,command.length())).trim();
        return value.replaceAll("^[\\\"']+|[\\\"']+$","").trim();
    }
    private static String dump() throws Exception {
        String s=run(new String[]{"/system/bin/sh","-c","uiautomator dump /sdcard/jg_tv_bridge_window.xml >/dev/null 2>&1; cat /sdcard/jg_tv_bridge_window.xml"});
        return s != null && s.contains("<hierarchy") ? s : null;
    }
    private static String run(String[] args) throws Exception {
        Method m=Shizuku.class.getDeclaredMethod("newProcess",String[].class,String[].class,String.class);m.setAccessible(true);
        Process p=(Process)m.invoke(null,args,null,null); InputStream in=p.getInputStream(); ByteArrayOutputStream out=new ByteArrayOutputStream();
        byte[] b=new byte[4096];int n;while((n=in.read(b))!=-1){out.write(b,0,n);if(out.size()>1048576)break;} int code=p.waitFor();
        if(code!=0&&out.size()==0)throw new Exception("Shizuku shell exit "+code);return new String(out.toByteArray(),"UTF-8");
    }
    private static void tap(Node n)throws Exception{if(n==null)throw new Exception("Control no encontrado");run(new String[]{"/system/bin/input","tap",String.valueOf(n.x),String.valueOf(n.y)});}
    private static Node node(String tag){String b=attr(tag,"bounds");if(b==null)return null;Matcher m=Pattern.compile("\\[(\\d+),(\\d+)\\]\\[(\\d+),(\\d+)\\]").matcher(b);if(!m.find())return null;int l=Integer.parseInt(m.group(1)),t=Integer.parseInt(m.group(2)),r=Integer.parseInt(m.group(3)),d=Integer.parseInt(m.group(4));return r>l&&d>t?new Node((l+r)/2,(t+d)/2):null;}
    private static String attr(String tag,String name){Matcher m=Pattern.compile("\\b"+Pattern.quote(name)+"=\"([^\"]*)\"").matcher(tag);return m.find()?m.group(1):null;}
    private static String hierarchyPackage(String xml){Matcher m=Pattern.compile("<hierarchy[^>]*package=\"([^\"]*)\"").matcher(xml);return m.find()?m.group(1):"";}
    private static String fingerprint(String xml){return Integer.toHexString(norm(xml).hashCode());}
    private static void remember(Context c,String pkg,String xml,JSONArray controls){String key=pkg.replaceAll("[^A-Za-z0-9_.]","_");if(xml.length()>50000)xml=xml.substring(0,50000);c.getSharedPreferences("jg_screen_memory",Context.MODE_PRIVATE).edit().putString(key,xml).putString(key+"_controls",controls==null?"[]":controls.toString()).putLong(key+"_time",System.currentTimeMillis()).apply();}
    private static String norm(String s){return s==null?"":Normalizer.normalize(s.toLowerCase(Locale.ROOT),Normalizer.Form.NFD).replaceAll("\\p{InCombiningDiacriticalMarks}+","").replaceAll("[^a-z0-9. ]"," ").replaceAll("\\s+"," ").trim();}
    private static String val(String s){return s==null?"":s;}
    private static JSONObject fail(String e,String m)throws Exception{return new JSONObject().put("ok",false).put("error",e).put("message",m);}
    private static final class Node{final int x,y;Node(int a,int b){x=a;y=b;}}
}
