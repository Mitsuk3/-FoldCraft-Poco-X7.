package com.tungsten.fcl.upgrade;

import android.content.Context;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.Signature;
import com.tungsten.fclcore.util.io.NetworkUtils;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;

/** Only this fork's published ARM64 releases are eligible for in-app updates. */
public final class PocoReleaseFeed {
    private static final String REPO = "https://github.com/Mitsuk3/-FoldCraft-Poco-X7.";
    private PocoReleaseFeed() {}

    public static ArrayList<RemoteVersion> fetch() throws Exception {
        ArrayList<RemoteVersion> result = new ArrayList<>();
        JSONArray releases = new JSONArray(NetworkUtils.doGet(NetworkUtils.toURL(UpdateChecker.UPDATE_CHECK_URL)));
        for (int i = 0; i < releases.length(); i++) {
            JSONObject r = releases.optJSONObject(i);
            if (r == null || r.optBoolean("draft") || r.optBoolean("prerelease")) continue;
            String tag = r.optString("tag_name");
            if (!tag.matches("poco-v[0-9]+(\\.[0-9]+)+")) continue;
            JSONArray assets = r.optJSONArray("assets");
            if (assets == null) continue;
            for (int j = 0; j < assets.length(); j++) {
                JSONObject asset = assets.optJSONObject(j);
                if (asset == null) continue;
                String name = asset.optString("name");
                if (!name.matches("fold-craft-poco-[0-9]{1,9}-arm64-v8a\\.apk")) continue;
                String url = REPO + "/releases/download/" + tag + "/" + name;
                if (!url.equals(asset.optString("browser_download_url"))) continue;
                int code = Integer.parseInt(name.split("-")[3]);
                if (code <= 0) continue;
                ArrayList<RemoteVersion.Description> notes = new ArrayList<>();
                notes.add(new RemoteVersion.Description("pt", r.optString("body", "Nova versão do Astra Launcher.")));
                String digest = asset.optString("digest");
                if (!digest.matches("sha256:[0-9a-fA-F]{64}")) continue;
                RemoteVersion update = new RemoteVersion("release", code, tag.substring(6), r.optString("published_at"), notes, url, REPO + "/releases/tag/" + tag);
                update.setSha256(digest.substring(7));
                result.add(update);
            }
        }
        result.sort(Comparator.comparingInt(RemoteVersion::getVersionCode).reversed());
        return result;
    }

    @SuppressWarnings("deprecation")
    public static boolean validApk(Context context, File apk, int expectedCode) {
        try {
            PackageManager pm = context.getPackageManager();
            PackageInfo installed = pm.getPackageInfo(context.getPackageName(), PackageManager.GET_SIGNATURES);
            PackageInfo incoming = pm.getPackageArchiveInfo(apk.getAbsolutePath(), PackageManager.GET_SIGNATURES);
            if (incoming == null || !context.getPackageName().equals(incoming.packageName)
                    || incoming.versionCode != expectedCode || incoming.versionCode <= installed.versionCode
                    || incoming.signatures == null || installed.signatures == null
                    || incoming.signatures.length == 0) return false;
            Signature[] a = installed.signatures.clone(), b = incoming.signatures.clone();
            Comparator<Signature> cmp = Comparator.comparing(Signature::toCharsString);
            Arrays.sort(a, cmp); Arrays.sort(b, cmp);
            return Arrays.equals(a, b);
        } catch (Exception e) {
             return false; }
    }
}
