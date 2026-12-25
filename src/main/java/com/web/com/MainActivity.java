package com.web.com;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.MenuItem;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.ListView;
import android.widget.PopupMenu;
import android.widget.PopupWindow;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

/**
 * 列表页：列出本机保存的 code-server 配置，点击进入会话，长按编辑/删除。
 */
public class MainActivity extends Activity {

    private static final int REQ_PICK_AVATAR = 1001;
    private static final int REQ_CROP_AVATAR = 1002;

    private ProfileStore store;
    private ListView listView;
    private TextView emptyHint;
    private ProfileAdapter adapter;

    private ImageView dialogAvatar;
    private String pendingAvatar = "";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_list);

        store = new ProfileStore(this);
        listView = (ListView) findViewById(R.id.listView);
        emptyHint = (TextView) findViewById(R.id.emptyHint);
        adapter = new ProfileAdapter();
        listView.setAdapter(adapter);

        Button btnAdd = (Button) findViewById(R.id.btnAdd);
        btnAdd.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                showEditDialog(null);
            }
        });

        View btnHelp = findViewById(R.id.btnHelp);
        btnHelp.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                showHelpBubble(v);
            }
        });

        listView.setOnItemClickListener(new ListView.OnItemClickListener() {
            @Override
            public void onItemClick(android.widget.AdapterView<?> parent, View view, int position, long id) {
                openProfile(adapter.getItem(position));
            }
        });
    }

    @Override
    protected void onResume() {
        super.onResume();
        refresh();
    }

    private void refresh() {
        adapter.setItems(store.list());
        emptyHint.setVisibility(adapter.getCount() == 0 ? View.VISIBLE : View.GONE);
    }

    private void openProfile(Profile profile) {
        if (profile == null) return;
        Intent intent = new Intent(this, SessionActivity.class);
        intent.putExtra(SessionActivity.EXTRA_PROFILE_ID, profile.id);
        startActivity(intent);
    }

    /** 说明气泡：贴在帮助图标下方，点击外部区域关闭。 */
    private void showHelpBubble(View anchor) {
        View content = LayoutInflater.from(this).inflate(R.layout.popup_help, null);
        PopupWindow popup = new PopupWindow(content,
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, true);
        popup.setOutsideTouchable(true);
        popup.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        popup.showAsDropDown(anchor, 0, 24);
    }

    private void showEditDialog(final Profile profile) {
        View view = LayoutInflater.from(this).inflate(R.layout.dialog_profile, null);
        final EditText editName = (EditText) view.findViewById(R.id.editName);
        final EditText editPort = (EditText) view.findViewById(R.id.editPort);
        final EditText editPassword = (EditText) view.findViewById(R.id.editPassword);
        dialogAvatar = (ImageView) view.findViewById(R.id.dialogAvatar);
        View avatarRow = view.findViewById(R.id.avatarRow);

        pendingAvatar = profile != null ? profile.avatar : "";
        bindAvatar(dialogAvatar, pendingAvatar);

        if (profile != null) {
            editName.setText(profile.name);
            editPort.setText(String.valueOf(profile.port));
            editPassword.setText(profile.password);
        }

        avatarRow.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                showAvatarChooser();
            }
        });

        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle(profile == null ? R.string.add : R.string.edit)
                .setView(view)
                .setPositiveButton(R.string.save, null)
                .setNegativeButton(R.string.cancel, null)
                .create();

        dialog.show();
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                String name = editName.getText().toString().trim();
                String portStr = editPort.getText().toString().trim();
                String pwd = editPassword.getText().toString().trim();

                if (name.isEmpty()) {
                    Toast.makeText(MainActivity.this, R.string.err_name_empty, Toast.LENGTH_SHORT).show();
                    return;
                }
                int port;
                try {
                    port = Integer.parseInt(portStr);
                } catch (NumberFormatException e) {
                    Toast.makeText(MainActivity.this, R.string.err_port_invalid, Toast.LENGTH_SHORT).show();
                    return;
                }
                if (port < 1024 || port > 65535) {
                    Toast.makeText(MainActivity.this, R.string.err_port_invalid, Toast.LENGTH_SHORT).show();
                    return;
                }

                if (profile == null) {
                    Profile p = new Profile(store.nextId(), name, port, pwd, pendingAvatar);
                    store.save(p);
                } else {
                    profile.name = name;
                    profile.port = port;
                    profile.password = pwd;
                    profile.avatar = pendingAvatar;
                    store.save(profile);
                }
                refresh();
                dialog.dismiss();
            }
        });
    }

    /** 头像选择：从相册选图，或恢复默认。 */
    private void showAvatarChooser() {
        String[] items = {"从相册选择", "恢复默认头像"};
        new AlertDialog.Builder(this)
                .setItems(items, new android.content.DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(android.content.DialogInterface d, int which) {
                        if (which == 0) {
                            Intent pick = new Intent(Intent.ACTION_GET_CONTENT);
                            pick.setType("image/*");
                            startActivityForResult(Intent.createChooser(pick, "选择头像"), REQ_PICK_AVATAR);
                        } else {
                            pendingAvatar = "";
                            bindAvatar(dialogAvatar, "");
                        }
                    }
                })
                .show();
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQ_PICK_AVATAR && resultCode == RESULT_OK && data != null && data.getData() != null) {
            // 进入裁剪页调整取图位置
            Intent crop = new Intent(this, CropActivity.class);
            crop.setData(data.getData());
            startActivityForResult(crop, REQ_CROP_AVATAR);
        } else if (requestCode == REQ_CROP_AVATAR && resultCode == RESULT_OK && data != null) {
            String path = data.getStringExtra(CropActivity.EXTRA_AVATAR_PATH);
            if (path != null) {
                pendingAvatar = path;
                bindAvatar(dialogAvatar, path);
            } else {
                Toast.makeText(this, "裁剪失败", Toast.LENGTH_SHORT).show();
            }
        }
    }

    /** 绑定头像：路径有效则加载文件，否则用内置默认图。 */
    private void bindAvatar(ImageView iv, String path) {
        if (iv == null) return;
        if (path != null && !path.isEmpty() && new File(path).exists()) {
            Bitmap b = decodeAvatarFile(path);
            if (b != null) {
                iv.setImageBitmap(b);
                return;
            }
        }
        iv.setImageResource(R.drawable.ic_default_avatar);
    }

    private Bitmap decodeAvatarFile(String path) {
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inJustDecodeBounds = true;
        BitmapFactory.decodeFile(path, o);
        int sample = 1;
        while (o.outWidth / sample > 512 || o.outHeight / sample > 512) sample *= 2;
        o.inJustDecodeBounds = false;
        o.inSampleSize = sample;
        Bitmap b = BitmapFactory.decodeFile(path, o);
        if (b == null) return null;
        int s = Math.min(b.getWidth(), b.getHeight());
        int x = (b.getWidth() - s) / 2;
        int y = (b.getHeight() - s) / 2;
        return Bitmap.createBitmap(b, x, y, s, s);
    }

    private void showLongMenu(final View anchor, final Profile profile) {
        PopupMenu menu = new PopupMenu(this, anchor);
        menu.getMenu().add(0, 0, 0, R.string.edit);
        menu.getMenu().add(0, 1, 1, R.string.delete);
        menu.setOnMenuItemClickListener(new PopupMenu.OnMenuItemClickListener() {
            @Override
            public boolean onMenuItemClick(MenuItem item) {
                if (item.getItemId() == 0) {
                    showEditDialog(profile);
                } else {
                    store.delete(profile.id);
                    refresh();
                }
                return true;
            }
        });
        menu.show();
    }

    private class ProfileAdapter extends BaseAdapter {
        private final List<Profile> items = new ArrayList<>();

        void setItems(List<Profile> list) {
            items.clear();
            items.addAll(list);
            notifyDataSetChanged();
        }

        @Override
        public int getCount() {
            return items.size();
        }

        @Override
        public Profile getItem(int position) {
            return items.get(position);
        }

        @Override
        public long getItemId(int position) {
            return items.get(position).id;
        }

        @Override
        public View getView(int position, View convertView, ViewGroup parent) {
            View view = convertView;
            if (view == null) {
                view = LayoutInflater.from(MainActivity.this).inflate(R.layout.item_profile, parent, false);
            }
            final Profile item = items.get(position);
            TextView nameText = (TextView) view.findViewById(R.id.nameText);
            TextView portText = (TextView) view.findViewById(R.id.portText);
            ImageView avatarIcon = (ImageView) view.findViewById(R.id.avatarIcon);
            nameText.setText(item.name);
            portText.setText("127.0.0.1:" + item.port);
            bindAvatar(avatarIcon, item.avatar);

            view.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    openProfile(item);
                }
            });
            view.setOnLongClickListener(new View.OnLongClickListener() {
                @Override
                public boolean onLongClick(View v) {
                    showLongMenu(v, item);
                    return true;
                }
            });
            return view;
        }
    }
}
