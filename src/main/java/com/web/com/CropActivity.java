package com.web.com;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.os.Bundle;
import android.view.View;
import android.widget.Button;
import android.widget.Toast;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;

/**
 * 头像裁剪页：载入相册图片，拖动/缩放后裁出方形头像，回传私有文件路径。
 */
public class CropActivity extends Activity {

    public static final String EXTRA_AVATAR_PATH = "avatar_path";

    private CropView cropView;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_crop);

        cropView = (CropView) findViewById(R.id.cropView);
        Uri uri = getIntent().getData();

        Bitmap bitmap = decodeUri(uri);
        if (bitmap == null) {
            Toast.makeText(this, "图片读取失败", Toast.LENGTH_SHORT).show();
            setResult(RESULT_CANCELED);
            finish();
            return;
        }
        cropView.setImageBitmap(bitmap);

        Button btnCancel = (Button) findViewById(R.id.btnCancel);
        Button btnOk = (Button) findViewById(R.id.btnOk);
        btnCancel.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                setResult(RESULT_CANCELED);
                finish();
            }
        });
        btnOk.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Bitmap out = cropView.crop();
                if (out == null) {
                    Toast.makeText(CropActivity.this, "裁剪失败", Toast.LENGTH_SHORT).show();
                    return;
                }
                String path = saveAvatar(out);
                if (path == null) {
                    Toast.makeText(CropActivity.this, "保存失败", Toast.LENGTH_SHORT).show();
                    return;
                }
                Intent result = new Intent();
                result.putExtra(EXTRA_AVATAR_PATH, path);
                setResult(RESULT_OK, result);
                finish();
            }
        });
    }

    private Bitmap decodeUri(Uri uri) {
        try {
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inJustDecodeBounds = true;
            InputStream probe = getContentResolver().openInputStream(uri);
            BitmapFactory.decodeStream(probe, null, o);
            if (probe != null) probe.close();

            int sample = 1;
            while (o.outWidth / sample > 1024 || o.outHeight / sample > 1024) sample *= 2;

            BitmapFactory.Options o2 = new BitmapFactory.Options();
            o2.inSampleSize = sample;
            InputStream is = getContentResolver().openInputStream(uri);
            Bitmap bmp = BitmapFactory.decodeStream(is, null, o2);
            if (is != null) is.close();
            return bmp;
        } catch (Exception e) {
            return null;
        }
    }

    private String saveAvatar(Bitmap bitmap) {
        try {
            File dir = new File(getFilesDir(), "avatars");
            dir.mkdirs();
            File f = new File(dir, "avatar_" + System.currentTimeMillis() + ".jpg");
            FileOutputStream fos = new FileOutputStream(f);
            bitmap.compress(Bitmap.CompressFormat.JPEG, 90, fos);
            fos.flush();
            fos.close();
            return f.getAbsolutePath();
        } catch (Exception e) {
            return null;
        }
    }
}
