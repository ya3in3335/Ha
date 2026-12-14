package com.safisave.app.ui;

import android.app.RecoverableSecurityException;
import android.content.ActivityNotFoundException;
import android.content.ContentResolver;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.DocumentsContract;
import android.provider.MediaStore;
import android.text.format.DateUtils;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.PopupMenu;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.IntentSenderRequest;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.DiffUtil;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.ListAdapter;
import androidx.recyclerview.widget.RecyclerView;

import com.bumptech.glide.Glide;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.safisave.app.R;
import com.safisave.app.data.AppDatabase;
import com.safisave.app.data.DownloadEntity;
import com.safisave.app.engine.FormatOption;
import com.safisave.app.service.DownloadRepository;
import com.safisave.app.ui.widget.Springs;

import java.util.Collections;

/** Finished downloads: tap to play, long-press to share or delete. */
public class HistoryFragment extends Fragment {
    private HistoryAdapter adapter;
    private View empty;
    @Nullable private DownloadEntity pendingDelete;

    // Android 11+: deleting a file this install doesn't own needs the user's confirmation.
    private final ActivityResultLauncher<IntentSenderRequest> deleteRequest =
            registerForActivityResult(new ActivityResultContracts.StartIntentSenderForResult(), r -> {
                if (r.getResultCode() == android.app.Activity.RESULT_OK && pendingDelete != null) {
                    DownloadRepository.remove(requireContext(), pendingDelete);
                    Toast.makeText(requireContext(), R.string.deleted, Toast.LENGTH_SHORT).show();
                }
                pendingDelete = null;
            });

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle state) {
        return inflater.inflate(R.layout.fragment_history, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View v, @Nullable Bundle state) {
        empty = v.findViewById(R.id.empty);
        RecyclerView list = v.findViewById(R.id.list);
        int span = getResources().getConfiguration().screenWidthDp >= 600 ? 3 : 2;
        list.setLayoutManager(new GridLayoutManager(requireContext(), span));
        adapter = new HistoryAdapter();
        list.setAdapter(adapter);
        list.setItemAnimator(new SpringItemAnimator());
        AppDatabase.get(requireContext()).downloads().observeHistory().observe(getViewLifecycleOwner(), items -> {
            adapter.submitList(items == null ? Collections.emptyList() : items);
            boolean isEmpty = items == null || items.isEmpty();
            if (isEmpty && empty.getVisibility() != View.VISIBLE) {
                empty.setVisibility(View.VISIBLE);
                Springs.enter(empty, 60);
            } else if (!isEmpty) {
                empty.setVisibility(View.GONE);
            }
        });
    }

    private void play(DownloadEntity e) {
        if (e.outputUri == null) return;
        Intent i = new Intent(Intent.ACTION_VIEW)
                .setDataAndType(Uri.parse(e.outputUri), e.outputMime)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        try {
            startActivity(i);
        } catch (ActivityNotFoundException | SecurityException ex) {
            Toast.makeText(requireContext(), R.string.no_player, Toast.LENGTH_SHORT).show();
        }
    }

    private void share(DownloadEntity e) {
        if (e.outputUri == null) return;
        Intent send = new Intent(Intent.ACTION_SEND)
                .setType(e.outputMime)
                .putExtra(Intent.EXTRA_STREAM, Uri.parse(e.outputUri))
                .putExtra(Intent.EXTRA_TITLE, e.title)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        startActivity(Intent.createChooser(send, getString(R.string.action_share)));
    }

    private void confirmDelete(DownloadEntity e) {
        new MaterialAlertDialogBuilder(requireContext())
                .setTitle(R.string.delete_confirm_title)
                .setMessage(getString(R.string.delete_confirm_msg, e.outputName != null ? e.outputName : e.title))
                .setIcon(R.drawable.ic_delete)
                .setNegativeButton(R.string.action_cancel, null)
                .setPositiveButton(R.string.action_delete, (d, w) -> deleteFile(e))
                .show();
    }

    private void deleteFile(DownloadEntity e) {
        Context c = requireContext();
        ContentResolver cr = c.getContentResolver();
        Uri uri = e.outputUri != null ? Uri.parse(e.outputUri) : null;
        try {
            if (uri != null) {
                if (DocumentsContract.isDocumentUri(c, uri)) DocumentsContract.deleteDocument(cr, uri);
                else cr.delete(uri, null, null);
            }
        } catch (SecurityException se) {
            if (Build.VERSION.SDK_INT >= 30) {
                pendingDelete = e;
                deleteRequest.launch(new IntentSenderRequest.Builder(
                        MediaStore.createDeleteRequest(cr, Collections.singletonList(uri)).getIntentSender()).build());
                return;
            } else if (Build.VERSION.SDK_INT == 29 && se instanceof RecoverableSecurityException) {
                pendingDelete = e;
                deleteRequest.launch(new IntentSenderRequest.Builder(
                        ((RecoverableSecurityException) se).getUserAction().getActionIntent().getIntentSender()).build());
                return;
            }
        } catch (Exception ignored) {
            // File already gone: just drop the history row.
        }
        DownloadRepository.remove(c, e);
        Toast.makeText(c, R.string.deleted, Toast.LENGTH_SHORT).show();
    }

    private class HistoryAdapter extends ListAdapter<DownloadEntity, HistoryAdapter.Holder> {
        HistoryAdapter() {
            super(new DiffUtil.ItemCallback<DownloadEntity>() {
                @Override public boolean areItemsTheSame(@NonNull DownloadEntity a, @NonNull DownloadEntity b) { return a.id == b.id; }
                @Override public boolean areContentsTheSame(@NonNull DownloadEntity a, @NonNull DownloadEntity b) {
                    return a.completedAt == b.completedAt && a.fileSize == b.fileSize;
                }
            });
        }

        class Holder extends RecyclerView.ViewHolder {
            final ImageView thumb, kind;
            final TextView title, meta, size;

            Holder(View v) {
                super(v);
                thumb = v.findViewById(R.id.thumb);
                kind = v.findViewById(R.id.kind);
                title = v.findViewById(R.id.title);
                meta = v.findViewById(R.id.meta);
                size = v.findViewById(R.id.size);
            }
        }

        @NonNull
        @Override
        public Holder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            return new Holder(LayoutInflater.from(parent.getContext()).inflate(R.layout.item_history, parent, false));
        }

        @Override
        public void onBindViewHolder(@NonNull Holder h, int position) {
            DownloadEntity e = getItem(position);
            h.title.setText(e.title != null ? e.title : e.outputName);
            h.size.setText(FormatOption.formatBytes(e.fileSize));
            CharSequence when = DateUtils.getRelativeTimeSpanString(e.completedAt, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS);
            String fmt = e.formatLabel != null ? e.formatLabel : (e.outputMime != null ? e.outputMime : "");
            h.meta.setText(fmt + (fmt.isEmpty() ? "" : " · ") + when);
            h.kind.setImageResource(e.audioOnly ? R.drawable.ic_music : R.drawable.ic_movie);
            Object src = e.thumbnail != null ? e.thumbnail : (e.audioOnly || e.outputUri == null ? null : Uri.parse(e.outputUri));
            if (src != null) Glide.with(h.thumb).load(src).centerCrop().into(h.thumb);
            else h.thumb.setImageDrawable(null);

            h.itemView.setOnClickListener(c -> play(e));
            h.itemView.setOnLongClickListener(c -> {
                Haptics.tick(c);
                PopupMenu menu = new PopupMenu(requireContext(), c);
                menu.getMenu().add(0, 1, 0, R.string.action_play);
                menu.getMenu().add(0, 2, 1, R.string.action_share);
                menu.getMenu().add(0, 3, 2, R.string.action_delete_file);
                menu.getMenu().add(0, 4, 3, R.string.action_remove_history);
                menu.setOnMenuItemClickListener(item -> {
                    switch (item.getItemId()) {
                        case 1: play(e); return true;
                        case 2: share(e); return true;
                        case 3: confirmDelete(e); return true;
                        case 4: DownloadRepository.remove(requireContext(), e); return true;
                        default: return false;
                    }
                });
                menu.show();
                return true;
            });
        }
    }
}
