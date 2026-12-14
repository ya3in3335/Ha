package com.safisave.app.ui;

import android.os.Bundle;
import android.text.TextUtils;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.textfield.TextInputEditText;
import com.safisave.app.R;
import com.safisave.app.data.AppDatabase;
import com.safisave.app.data.CommandTemplate;
import com.safisave.app.service.DownloadRepository;

import java.util.ArrayList;
import java.util.List;

/** Power-user screen: run raw yt-dlp flags on a link and keep reusable templates. */
public class CommandsActivity extends AppCompatActivity {
    private TextInputEditText url, args;
    private final List<CommandTemplate> templates = new ArrayList<>();
    private RecyclerView.Adapter<?> adapter;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        WindowCompat.setDecorFitsSystemWindows(getWindow(), false);
        setContentView(R.layout.activity_commands);
        View body = findViewById(R.id.body);
        ViewCompat.setOnApplyWindowInsetsListener(body, (v, insets) -> {
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() | WindowInsetsCompat.Type.ime());
            int pad = Math.round(16 * getResources().getDisplayMetrics().density);
            v.setPadding(bars.left + pad, bars.top, bars.right + pad, bars.bottom);
            return insets;
        });
        url = findViewById(R.id.url);
        args = findViewById(R.id.args);
        findViewById(R.id.back).setOnClickListener(v -> finish());
        findViewById(R.id.run).setOnClickListener(this::run);
        findViewById(R.id.save).setOnClickListener(v -> save());

        RecyclerView list = findViewById(R.id.list);
        list.setLayoutManager(new LinearLayoutManager(this));
        adapter = new TemplateAdapter();
        list.setAdapter(adapter);
        list.setItemAnimator(new SpringItemAnimator());
        View empty = findViewById(R.id.empty);
        AppDatabase.get(this).commands().observeAll().observe(this, items -> {
            templates.clear();
            if (items != null) templates.addAll(items);
            adapter.notifyDataSetChanged();
            empty.setVisibility(templates.isEmpty() ? View.VISIBLE : View.GONE);
        });
    }

    private void run(View button) {
        String link = UrlUtils.firstUrl(url.getText());
        if (link == null) {
            url.setError(getString(R.string.invalid_url));
            Haptics.reject(url);
            return;
        }
        String raw = args.getText() != null ? args.getText().toString().trim() : "";
        DownloadRepository.enqueue(this, Jobs.custom(link, raw, getString(R.string.custom_label) + (raw.isEmpty() ? "" : " · " + raw)));
        Haptics.confirm(button);
        Toast.makeText(this, R.string.commands_queued, Toast.LENGTH_SHORT).show();
    }

    private void save() {
        String raw = args.getText() != null ? args.getText().toString().trim() : "";
        if (raw.isEmpty()) return;
        EditText name = new EditText(this);
        name.setHint(R.string.template_name_hint);
        int pad = Math.round(20 * getResources().getDisplayMetrics().density);
        android.widget.FrameLayout box = new android.widget.FrameLayout(this);
        box.setPadding(pad, pad / 2, pad, 0);
        box.addView(name);
        new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.commands_save)
                .setView(box)
                .setNegativeButton(R.string.action_cancel, null)
                .setPositiveButton(R.string.action_save, (d, w) -> {
                    CommandTemplate t = new CommandTemplate();
                    t.name = TextUtils.isEmpty(name.getText()) ? raw : name.getText().toString().trim();
                    t.args = raw;
                    AppDatabase.IO.execute(() -> AppDatabase.get(this).commands().insert(t));
                    Toast.makeText(this, R.string.template_saved, Toast.LENGTH_SHORT).show();
                })
                .show();
    }

    private class TemplateAdapter extends RecyclerView.Adapter<TemplateAdapter.Holder> {
        class Holder extends RecyclerView.ViewHolder {
            final TextView name, args;
            Holder(View v) {
                super(v);
                name = v.findViewById(R.id.name);
                args = v.findViewById(R.id.args);
            }
        }

        @NonNull
        @Override
        public Holder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            return new Holder(LayoutInflater.from(parent.getContext()).inflate(R.layout.item_template, parent, false));
        }

        @Override
        public void onBindViewHolder(@NonNull Holder h, int position) {
            CommandTemplate t = templates.get(position);
            h.name.setText(t.name);
            h.args.setText(t.args);
            h.itemView.setOnClickListener(v -> {
                Haptics.tick(v);
                args.setText(t.args);
            });
            h.itemView.setOnLongClickListener(v -> {
                new MaterialAlertDialogBuilder(CommandsActivity.this)
                        .setTitle(R.string.template_delete)
                        .setMessage(t.name)
                        .setNegativeButton(R.string.action_cancel, null)
                        .setPositiveButton(R.string.action_delete, (d, w) ->
                                AppDatabase.IO.execute(() -> AppDatabase.get(CommandsActivity.this).commands().delete(t)))
                        .show();
                return true;
            });
        }

        @Override
        public int getItemCount() { return templates.size(); }
    }
}
