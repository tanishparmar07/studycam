package com.tanish.wakeup;

import android.content.Context;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.provider.DocumentsContract;

import org.json.JSONArray;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;

final class Deck {
    private Deck() {}

    interface Opener {
        InputStream open() throws Exception;
    }

    static List<String> userPics(Context c) {
        List<String> out = new ArrayList<>();
        try {
            JSONArray arr = new JSONArray(Data.sp(c).getString("pic_uris", "[]"));
            for (int i = 0; i < arr.length(); i++) out.add("u:" + arr.getString(i));
        } catch (Exception e) {
            // ignore
        }
        return out;
    }

    static int builtInCount(Context c) {
        try {
            String[] f = c.getAssets().list("pics");
            return f == null ? 0 : f.length;
        } catch (Exception e) {
            return 0;
        }
    }

    static List<String> all(Context c) {
        List<String> l = new ArrayList<>();
        try {
            String[] f = c.getAssets().list("pics");
            if (f != null) for (String s : f) l.add("a:" + s);
        } catch (Exception e) {
            // ignore
        }
        l.addAll(userPics(c));
        for (int i = 0; i < Lines.QUOTES.length; i++) l.add("t:" + i);
        return l;
    }

    private static List<String> read(SharedPreferences sp, String key) {
        List<String> out = new ArrayList<>();
        try {
            JSONArray arr = new JSONArray(sp.getString(key, "[]"));
            for (int i = 0; i < arr.length(); i++) out.add(arr.getString(i));
        } catch (Exception e) {
            // ignore
        }
        return out;
    }

    private static String write(List<String> l) {
        JSONArray arr = new JSONArray();
        for (String s : l) arr.put(s);
        return arr.toString();
    }

    static synchronized String next(Context c) {
        SharedPreferences sp = Data.sp(c);
        List<String> all = all(c);
        List<String> rem = read(sp, "deck_rem");
        List<String> seen = read(sp, "deck_seen");
        Set<String> avail = new HashSet<>(all);
        rem.retainAll(avail);
        seen.retainAll(avail);
        Random r = new Random();
        Set<String> known = new HashSet<>(rem);
        known.addAll(seen);
        for (String id : all) {
            if (!known.contains(id)) {
                rem.add(r.nextInt(rem.size() + 1), id);
            }
        }
        if (rem.isEmpty()) {
            String last = seen.isEmpty() ? "" : seen.get(seen.size() - 1);
            seen.clear();
            rem.addAll(all);
            Collections.shuffle(rem, r);
            if (rem.size() > 1 && rem.get(0).equals(last)) {
                Collections.swap(rem, 0, 1 + r.nextInt(rem.size() - 1));
            }
        }
        String pick = rem.remove(0);
        seen.add(pick);
        sp.edit().putString("deck_rem", write(rem)).putString("deck_seen", write(seen)).apply();
        return pick;
    }

    static String random(Context c) {
        List<String> a = all(c);
        return a.get(new Random().nextInt(a.size()));
    }

    static int remaining(Context c) {
        return read(Data.sp(c), "deck_rem").size();
    }

    static Bitmap load(final Context c, final String id, int maxPx) {
        try {
            if (id.startsWith("a:")) {
                final String name = id.substring(2);
                return decode(new Opener() {
                    @Override
                    public InputStream open() throws Exception {
                        return c.getAssets().open("pics/" + name);
                    }
                }, maxPx);
            }
            if (id.startsWith("u:")) {
                final Uri u = Uri.parse(id.substring(2));
                return decode(new Opener() {
                    @Override
                    public InputStream open() throws Exception {
                        return c.getContentResolver().openInputStream(u);
                    }
                }, maxPx);
            }
        } catch (Exception e) {
            // fall through
        }
        return null;
    }

    private static Bitmap decode(Opener o, int maxPx) throws Exception {
        BitmapFactory.Options b = new BitmapFactory.Options();
        b.inJustDecodeBounds = true;
        InputStream s = o.open();
        try {
            BitmapFactory.decodeStream(s, null, b);
        } finally {
            if (s != null) s.close();
        }
        int sample = 1;
        int big = Math.max(b.outWidth, b.outHeight);
        while (big / sample > maxPx) sample *= 2;
        BitmapFactory.Options d = new BitmapFactory.Options();
        d.inSampleSize = sample;
        s = o.open();
        try {
            return BitmapFactory.decodeStream(s, null, d);
        } finally {
            if (s != null) s.close();
        }
    }

    static int scan(Context c, Uri tree) {
        List<String> out = new ArrayList<>();
        Set<String> keys = new HashSet<>();
        try {
            String rootId = DocumentsContract.getTreeDocumentId(tree);
            walk(c, tree, rootId, out, keys, 0);
        } catch (Exception e) {
            // ignore
        }
        JSONArray arr = new JSONArray();
        for (String s : out) arr.put(s);
        Data.sp(c).edit().putString("pic_uris", arr.toString()).apply();
        return out.size();
    }

    private static void walk(Context c, Uri tree, String docId, List<String> out, Set<String> keys, int depth) {
        if (depth > 6 || out.size() > 5000) return;
        Uri children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, docId);
        Cursor cur = null;
        List<String> dirs = new ArrayList<>();
        try {
            cur = c.getContentResolver().query(children, new String[]{
                DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                DocumentsContract.Document.COLUMN_MIME_TYPE,
                DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                DocumentsContract.Document.COLUMN_SIZE}, null, null, null);
            if (cur == null) return;
            while (cur.moveToNext()) {
                String id = cur.getString(0);
                String mime = cur.getString(1);
                String name = cur.getString(2);
                long size = cur.isNull(3) ? 0 : cur.getLong(3);
                if (DocumentsContract.Document.MIME_TYPE_DIR.equals(mime)) {
                    dirs.add(id);
                } else if (mime != null && mime.startsWith("image/")) {
                    String key = name + "|" + size;
                    if (keys.add(key)) {
                        out.add(DocumentsContract.buildDocumentUriUsingTree(tree, id).toString());
                    }
                }
            }
        } catch (Exception e) {
            // ignore
        } finally {
            if (cur != null) cur.close();
        }
        for (String d : dirs) walk(c, tree, d, out, keys, depth + 1);
    }
}
