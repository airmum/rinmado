package app.rinmado.palette;

import android.content.ComponentName;
import android.content.ContentResolver;
import android.content.ContentUris;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.net.Uri;
import android.provider.CalendarContract;
import android.provider.ContactsContract;
import android.provider.DocumentsContract;
import android.provider.Settings;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.TimeZone;
import java.util.List;
import java.util.concurrent.TimeUnit;

final class DeviceIndex {
    enum Kind {
        APP("アプリ"), COMMAND("操作"), CONTACT("連絡先"), EVENT("予定"), FILE("ファイル"), CALC("計算・変換");
        final String label;
        Kind(String label) { this.label = label; }
    }
    record Entry(String id, String title, String alias, Kind kind, Intent action, ComponentName icon,
                 String detail, Uri meeting, boolean hasPhone) {
        Entry(String id, String title, String alias, Kind kind, Intent action, ComponentName icon) {
            this(id, title, alias, kind, action, icon, "", null, false);
        }
    }

    private final Context context;
    private final SharedPreferences preferences;

    DeviceIndex(Context context, SharedPreferences preferences) {
        this.context = context;
        this.preferences = preferences;
    }

    List<Entry> apps() {
        return AppCatalog.read(context, preferences).apps();
    }

    List<Entry> enumerate() {
        var result = new ArrayList<Entry>();
        var pm = context.getPackageManager();
        var launch = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
        for (var activity : pm.queryIntentActivities(launch, PackageManager.ResolveInfoFlags.of(0))) {
            var component = new ComponentName(activity.activityInfo.packageName, activity.activityInfo.name);
            if (component.getPackageName().equals(context.getPackageName())) continue;
            String id = "app:" + component.flattenToShortString();
            Intent open = appIntent(component);
            result.add(new Entry(id, activity.loadLabel(pm).toString(),
                preferences.getString("alias:" + id, ""), Kind.APP, open, component));
        }
        result.add(command("wifi", "Wi-Fi 設定", "わいふぁい 無線 wifi", Settings.ACTION_WIFI_SETTINGS));
        result.add(command("bluetooth", "Bluetooth 設定", "ぶるーとぅーす", Settings.ACTION_BLUETOOTH_SETTINGS));
        result.add(command("battery", "バッテリー設定", "ばってりー でんち 省電力", Settings.ACTION_BATTERY_SAVER_SETTINGS));
        result.add(command("phone", "Android 設定", "せってい 端末", Settings.ACTION_SETTINGS));
        return result;
    }

    static Intent appIntent(ComponentName component) {
        return Intent.makeMainActivity(component).addFlags(Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED);
    }
    static boolean hasLaunchComponent(Context context,ComponentName component) {
        if(component==null)return false;
        var intent=new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
            .setPackage(component.getPackageName());
        return context.getPackageManager().queryIntentActivities(intent,PackageManager.ResolveInfoFlags.of(0))
            .stream().anyMatch(result->result.activityInfo.packageName.equals(component.getPackageName())
                && result.activityInfo.name.equals(component.getClassName()));
    }

    // An update can replace a launch alias while a search result or pin still
    // points at the previous component. Resolve a fresh front door in that package.
    static boolean launchApp(Context context, ComponentName component) {
        if(component==null)return false;
        try {
            context.getSystemService(android.content.pm.LauncherApps.class)
                .startMainActivity(component,android.os.Process.myUserHandle(),null,null);
            return true;
        } catch(android.content.ActivityNotFoundException | SecurityException unavailable) {
            // Some exported activities are launchable through only the regular intent path.
        }
        try {
            context.startActivity(appIntent(component));
            return true;
        } catch(android.content.ActivityNotFoundException | SecurityException unavailable) {
            var fallback=context.getPackageManager().getLaunchIntentForPackage(component.getPackageName());
            if(fallback==null || component.equals(fallback.getComponent()))return false;
            try {
                context.startActivity(fallback.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                return true;
            } catch(android.content.ActivityNotFoundException | SecurityException stillUnavailable) {
                return false;
            }
        }
    }
    private static Entry command(String id, String title, String alias, String action) {
        return new Entry("command:" + id, title, alias, Kind.COMMAND, new Intent(action), null);
    }

    static boolean granted(Context context, String permission) {
        return context.checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED;
    }

    void contacts(List<Entry> result) {
        var c = ContactsContract.Contacts.CONTENT_URI;
        String[] fields = {"_id", "lookup", "display_name", "phonetic_name", ContactsContract.Contacts.HAS_PHONE_NUMBER};
        try (Cursor cursor = context.getContentResolver().query(c, fields, null, null, "display_name COLLATE LOCALIZED ASC")) {
            if (cursor == null) throw new IllegalStateException();
            for (int i = 0; i < 4000 && cursor.moveToNext(); i++) {
                if (Thread.currentThread().isInterrupted()) return;
                String name = cursor.getString(2);
                Uri uri = ContactsContract.Contacts.getLookupUri(cursor.getLong(0), cursor.getString(1));
                if (name == null || name.isBlank() || uri == null) continue;
                String reading = cursor.getString(3);
                result.add(new Entry("contact:" + cursor.getLong(0), name, reading == null ? "" : reading,
                    Kind.CONTACT, new Intent(Intent.ACTION_VIEW, uri), null, "", null, cursor.getInt(4) != 0));
            }
        }
    }

    List<String> phoneNumbers(Uri lookup) {
        var contact = ContactsContract.Contacts.lookupContact(context.getContentResolver(), lookup);
        if (contact == null) return List.of();
        var phone = ContactsContract.CommonDataKinds.Phone.CONTENT_URI;
        var numbers = new LinkedHashSet<String>();
        try (Cursor cursor = context.getContentResolver().query(phone,
                new String[]{ContactsContract.CommonDataKinds.Phone.NUMBER},
                ContactsContract.CommonDataKinds.Phone.CONTACT_ID + "=?",
                new String[]{Long.toString(ContentUris.parseId(contact))}, null)) {
            if (cursor == null) return List.of();
            while (cursor.moveToNext()) {
                String number = cursor.getString(0);
                if (number != null && !number.isBlank()) numbers.add(number.strip());
            }
        }
        return List.copyOf(numbers);
    }

    void events(List<Entry> result) {
        long now = System.currentTimeMillis();
        var uri = CalendarContract.Instances.CONTENT_URI.buildUpon();
        ContentUris.appendId(uri, now);
        ContentUris.appendId(uri, now + TimeUnit.DAYS.toMillis(90));
        String[] fields = {"event_id", "title", "begin", "allDay", "description", "eventLocation"};
        var dayFormat = android.text.format.DateFormat.getMediumDateFormat(context);
        dayFormat.setTimeZone(TimeZone.getTimeZone("UTC"));
        var dateFormat = android.text.format.DateFormat.getMediumDateFormat(context);
        var timeFormat = android.text.format.DateFormat.getTimeFormat(context);
        var seen = new HashSet<Long>();
        try (Cursor cursor = context.getContentResolver().query(uri.build(), fields, "visible = 1", null, "begin ASC")) {
            if (cursor == null) throw new IllegalStateException();
            while (result.size() < 500 && cursor.moveToNext()) {
                if (Thread.currentThread().isInterrupted()) return;
                long id = cursor.getLong(0);
                String title = cursor.getString(1);
                if (title == null || title.isBlank() || !seen.add(id)) continue;
                long begin = cursor.getLong(2);
                Uri item = ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, id);
                Intent action = new Intent(Intent.ACTION_VIEW, item).putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, begin);
                String meeting = MeetingLinks.find(cursor.getString(5), cursor.getString(4));
                Date date = new Date(begin);
                String detail = cursor.getInt(3) != 0 ? dayFormat.format(date) + " · 終日"
                    : dateFormat.format(date) + "  " + timeFormat.format(date);
                result.add(new Entry("event:" + id, title, "", Kind.EVENT, action, null,
                    detail, meeting == null ? null : Uri.parse(meeting), false));
            }
        }
    }

    void files(List<Entry> result, Uri tree) {
        ContentResolver resolver = context.getContentResolver();
        var pending = new ArrayDeque<String>();
        var visited = new HashSet<String>();
        String root = DocumentsContract.getTreeDocumentId(tree);
        pending.add(root);
        visited.add(root);
        String[] fields = {DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME, DocumentsContract.Document.COLUMN_MIME_TYPE};
        while (!pending.isEmpty() && visited.size() < 2000) {
            if (Thread.currentThread().isInterrupted()) return;
            Uri children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, pending.remove());
            try (Cursor cursor = resolver.query(children, fields, null, null, null)) {
                if (cursor == null) throw new IllegalStateException();
                while (visited.size() < 2000 && cursor.moveToNext()) {
                    if (Thread.currentThread().isInterrupted()) return;
                    String id = cursor.getString(0);
                    if (id == null || !visited.add(id)) continue;
                    String mime = cursor.getString(2);
                    if (DocumentsContract.Document.MIME_TYPE_DIR.equals(mime)) {
                        pending.add(id);
                        continue;
                    }
                    String title = cursor.getString(1);
                    if (title == null || title.isBlank()) continue;
                    Uri uri = DocumentsContract.buildDocumentUriUsingTree(tree, id);
                    Intent action = new Intent(Intent.ACTION_VIEW).setDataAndType(uri, mime == null ? "application/octet-stream" : mime)
                        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                    result.add(new Entry("file:" + id, title, "", Kind.FILE, action, null));
                }
            }
        }
    }
}
