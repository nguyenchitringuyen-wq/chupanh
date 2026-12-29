package vn.chupanh;

import android.app.*;
import android.content.*;
import android.graphics.*;
import android.net.Uri;
import android.os.*;
import android.provider.MediaStore;
import android.view.*;
import android.widget.*;
import androidx.core.content.FileProvider;
import java.io.*;
import java.text.SimpleDateFormat;
import java.util.*;
import java.util.zip.*;

public class MainActivity extends Activity {
    private EditText folderName;
    private TextView count;
    private GridView grid;
    private File[] photos = new File[0];
    private File pending;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(24, 24, 24, 24);
        root.setFitsSystemWindows(true);

        folderName = new EditText(this);
        folderName.setSingleLine();
        folderName.setHint("Tên thư mục");
        folderName.setText(getPreferences(0).getString("folder", "AnhCuaToi"));
        root.addView(folderName);

        addButton(root, "Mở thư mục này", v -> refresh());
        addButton(root, "📷 Chụp ảnh", v -> takePhoto());
        addButton(root, "📦 Đóng gói ZIP và chia sẻ", v -> share());

        count = new TextView(this);
        root.addView(count);

        grid = new GridView(this);
        grid.setNumColumns(3);
        grid.setVerticalSpacing(8);
        grid.setHorizontalSpacing(8);
        grid.setOnItemLongClickListener((a, v, pos, id) -> {
            File f = photos[pos];
            new AlertDialog.Builder(this).setMessage("Xóa " + f.getName() + "?")
                .setPositiveButton("Xóa", (d, w) -> { f.delete(); refresh(); })
                .setNegativeButton("Hủy", null).show();
            return true;
        });
        root.addView(grid, new LinearLayout.LayoutParams(-1, 0, 1));
        setContentView(root);

        if (state != null && state.getString("pending") != null) pending = new File(state.getString("pending"));
        refresh();
    }

    private void addButton(LinearLayout root, String text, View.OnClickListener click) {
        Button b = new Button(this);
        b.setText(text);
        b.setOnClickListener(click);
        root.addView(b);
    }

    private String name() {
        String n = folderName.getText().toString().trim().replaceAll("[\\\\/:*?\"<>|.]", "_");
        return n.isEmpty() ? "AnhCuaToi" : n;
    }

    private File folder() {
        File d = new File(getExternalFilesDir(Environment.DIRECTORY_PICTURES), name());
        d.mkdirs();
        return d;
    }

    private Uri uri(File f) {
        return FileProvider.getUriForFile(this, "vn.chupanh.files", f);
    }

    private void takePhoto() {
        String time = new SimpleDateFormat("yyyyMMdd_HHmmss_SSS", Locale.US).format(new Date());
        pending = new File(folder(), "IMG_" + time + ".jpg");
        Intent i = new Intent(MediaStore.ACTION_IMAGE_CAPTURE).putExtra(MediaStore.EXTRA_OUTPUT, uri(pending));
        i.addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
        i.setClipData(ClipData.newRawUri("", uri(pending)));
        try {
            startActivityForResult(i, 1);
        } catch (ActivityNotFoundException e) {
            toast("Không tìm thấy ứng dụng camera");
        }
    }

    @Override protected void onActivityResult(int code, int result, Intent data) {
        if (pending != null && (result != RESULT_OK || pending.length() == 0)) pending.delete();
        pending = null;
        refresh();
    }

    @Override protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        if (pending != null) out.putString("pending", pending.getAbsolutePath());
    }

    private void refresh() {
        getPreferences(0).edit().putString("folder", name()).apply();
        File[] found = folder().listFiles((d, n) -> n.endsWith(".jpg"));
        photos = found == null ? new File[0] : found;
        Arrays.sort(photos, Collections.reverseOrder());
        count.setText(name() + ": " + photos.length + " ảnh (nhấn giữ ảnh để xóa)");
        grid.setAdapter(new BaseAdapter() {
            public int getCount() { return photos.length; }
            public Object getItem(int p) { return photos[p]; }
            public long getItemId(int p) { return p; }
            public View getView(int p, View old, ViewGroup parent) {
                ImageView v = old != null ? (ImageView) old : new ImageView(MainActivity.this);
                v.setLayoutParams(new AbsListView.LayoutParams(-1, 320));
                v.setScaleType(ImageView.ScaleType.CENTER_CROP);
                BitmapFactory.Options o = new BitmapFactory.Options();
                o.inSampleSize = 8;
                v.setImageBitmap(BitmapFactory.decodeFile(photos[p].getPath(), o));
                return v;
            }
        });
    }

    private void share() {
        refresh();
        if (photos.length == 0) { toast("Thư mục chưa có ảnh"); return; }
        final File[] files = photos;
        final File zip = new File(getCacheDir(), name() + ".zip");
        final String dir = name();
        toast("Đang nén...");
        new Thread(() -> {
            try (ZipOutputStream out = new ZipOutputStream(new FileOutputStream(zip))) {
                byte[] buf = new byte[65536];
                for (File f : files) {
                    out.putNextEntry(new ZipEntry(dir + "/" + f.getName()));
                    try (InputStream in = new FileInputStream(f)) {
                        int n;
                        while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
                    }
                    out.closeEntry();
                }
            } catch (IOException e) {
                runOnUiThread(() -> toast("Lỗi nén: " + e.getMessage()));
                return;
            }
            runOnUiThread(() -> {
                Intent i = new Intent(Intent.ACTION_SEND).setType("application/zip")
                    .putExtra(Intent.EXTRA_STREAM, uri(zip))
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                i.setClipData(ClipData.newRawUri("", uri(zip)));
                startActivity(Intent.createChooser(i, "Chia sẻ " + zip.getName()));
            });
        }).start();
    }

    private void toast(String s) { Toast.makeText(this, s, Toast.LENGTH_SHORT).show(); }
}
