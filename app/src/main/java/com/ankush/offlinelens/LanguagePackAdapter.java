package com.ankush.offlinelens;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageButton;
import android.widget.ProgressBar;
import android.widget.TextView;
import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;
import com.google.android.material.button.MaterialButton;
import java.util.List;

public class LanguagePackAdapter extends RecyclerView.Adapter<LanguagePackAdapter.VH> {

    public interface OnPackActionListener {
        void onDownload(LanguageItem item, int position);
        void onDelete(LanguageItem item, int position);
    }

    private final List<LanguageItem> items;
    private final OnPackActionListener listener;

    public LanguagePackAdapter(List<LanguageItem> items, OnPackActionListener listener) {
        this.items = items;
        this.listener = listener;
    }

    @NonNull
    @Override
    public VH onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View v = LayoutInflater.from(parent.getContext()).inflate(R.layout.item_language_pack, parent, false);
        return new VH(v);
    }

    @Override
    public void onBindViewHolder(@NonNull VH h, int position) {
        LanguageItem item = items.get(position);
        h.tvName.setText(item.name);

        if (item.isDownloading) {
            h.pb.setVisibility(View.VISIBLE);
            h.btnDownload.setVisibility(View.GONE);
            h.btnDelete.setVisibility(View.GONE);
        } else if (item.isDownloaded) {
            h.pb.setVisibility(View.GONE);
            h.btnDownload.setVisibility(View.GONE);
            h.btnDelete.setVisibility(item.code.equals("en") ? View.GONE : View.VISIBLE);
        } else {
            h.pb.setVisibility(View.GONE);
            h.btnDownload.setVisibility(View.VISIBLE);
            h.btnDelete.setVisibility(View.GONE);
        }

        h.btnDownload.setOnClickListener(v -> listener.onDownload(item, h.getBindingAdapterPosition()));
        h.btnDelete.setOnClickListener(v -> listener.onDelete(item, h.getBindingAdapterPosition()));
    }

    @Override
    public int getItemCount() {
        return items.size();
    }

    static class VH extends RecyclerView.ViewHolder {
        TextView tvName;
        ProgressBar pb;
        MaterialButton btnDownload;
        ImageButton btnDelete;

        VH(View v) {
            super(v);
            tvName = v.findViewById(R.id.tvLangName);
            pb = v.findViewById(R.id.pbPack);
            btnDownload = v.findViewById(R.id.btnDownloadPack);
            btnDelete = v.findViewById(R.id.btnDeletePack);
        }
    }
}
