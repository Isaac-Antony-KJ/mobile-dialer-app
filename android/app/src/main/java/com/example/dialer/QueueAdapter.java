package com.example.dialer;

import android.content.Context;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;

import java.util.List;
import java.util.Locale;

public class QueueAdapter extends BaseAdapter {

    private final Context context;
    private final List<QueueItem> queue;
    private final int currentIndex;
    private final OnItemClickListener listener;

    public interface OnItemClickListener {
        void onItemClick(int position);
        void onItemLongClick(int position);
    }

    public QueueAdapter(Context context, List<QueueItem> queue, int currentIndex, OnItemClickListener listener) {
        this.context = context;
        this.queue = queue;
        this.currentIndex = currentIndex;
        this.listener = listener;
    }

    @Override
    public int getCount() {
        return queue.size();
    }

    @Override
    public QueueItem getItem(int position) {
        return queue.get(position);
    }

    @Override
    public long getItemId(int position) {
        return position;
    }

    @Override
    public View getView(int position, View convertView, @NonNull ViewGroup parent) {
        ViewHolder holder;
        if (convertView == null) {
            convertView = LayoutInflater.from(context).inflate(R.layout.item_queue, parent, false);
            holder = new ViewHolder(convertView);
            convertView.setTag(holder);
        } else {
            holder = (ViewHolder) convertView.getTag();
        }

        QueueItem item = queue.get(position);
        boolean isCurrent = position == currentIndex && "pending".equals(item.status);

        // Position
        holder.tvPosition.setText(String.format(Locale.US, "%d.", position + 1));

        // Name
        holder.tvName.setText(item.name);

        // Phone
        holder.tvPhone.setText(item.phone);

        // Note indicator
        boolean hasNote = item.note != null && !item.note.isEmpty();
        holder.ivNote.setVisibility(hasNote ? View.VISIBLE : View.GONE);

        // Status dot and badge
        int statusColor = getStatusColor(item.status, isCurrent);
        holder.ivStatusDot.setBackgroundColor(statusColor);

        String statusLabel = getStatusLabel(item.status);
        holder.tvStatus.setText(statusLabel);
        holder.tvStatus.setBackgroundColor(statusColor);
        holder.tvStatus.setTextColor(ContextCompat.getColor(context, R.color.on_accent));

        // Strikethrough for completed items
        if (!"pending".equals(item.status)) {
            holder.tvName.setPaintFlags(holder.tvName.getPaintFlags() | android.graphics.Paint.STRIKE_THRU_TEXT_FLAG);
            holder.tvPhone.setPaintFlags(holder.tvPhone.getPaintFlags() | android.graphics.Paint.STRIKE_THRU_TEXT_FLAG);
            holder.tvPosition.setPaintFlags(holder.tvPosition.getPaintFlags() | android.graphics.Paint.STRIKE_THRU_TEXT_FLAG);
        } else {
            holder.tvName.setPaintFlags(holder.tvName.getPaintFlags() & ~android.graphics.Paint.STRIKE_THRU_TEXT_FLAG);
            holder.tvPhone.setPaintFlags(holder.tvPhone.getPaintFlags() & ~android.graphics.Paint.STRIKE_THRU_TEXT_FLAG);
            holder.tvPosition.setPaintFlags(holder.tvPosition.getPaintFlags() & ~android.graphics.Paint.STRIKE_THRU_TEXT_FLAG);
        }

        // Highlight current item
        if (isCurrent) {
            holder.tvName.setTextColor(ContextCompat.getColor(context, R.color.queue_board_current));
            holder.tvPosition.setTextColor(ContextCompat.getColor(context, R.color.queue_board_current));
            int currentColor = ContextCompat.getColor(context, R.color.board_current);
            convertView.setBackgroundColor((currentColor & 0x00FFFFFF) | 0x1E000000); // 30/255 alpha
        } else {
            holder.tvName.setTextColor(ContextCompat.getColor(context, R.color.queue_text_primary));
            holder.tvPosition.setTextColor(ContextCompat.getColor(context, R.color.queue_muted));
            convertView.setBackgroundColor(android.graphics.Color.TRANSPARENT);
        }

        // Click listeners
        convertView.setOnClickListener(v -> {
            if (listener != null) listener.onItemClick(position);
        });
        convertView.setOnLongClickListener(v -> {
            if (listener != null) listener.onItemLongClick(position);
            return true;
        });

        return convertView;
    }

    private int getStatusColor(String status, boolean isCurrent) {
        if ("pending".equals(status)) {
            return isCurrent ? ContextCompat.getColor(context, R.color.queue_board_current)
                            : ContextCompat.getColor(context, R.color.queue_board_idle);
        }
        if ("answered".equals(status)) return ContextCompat.getColor(context, R.color.queue_outcome_answered);
        if ("no-answer".equals(status)) return ContextCompat.getColor(context, R.color.queue_outcome_noanswer);
        if ("voicemail".equals(status)) return ContextCompat.getColor(context, R.color.queue_outcome_voicemail);
        if ("callback".equals(status)) return ContextCompat.getColor(context, R.color.queue_outcome_callback);
        if ("skipped".equals(status)) return ContextCompat.getColor(context, R.color.queue_outcome_skipped);
        return ContextCompat.getColor(context, R.color.queue_board_idle);
    }

    private String getStatusLabel(String status) {
        if ("pending".equals(status)) return "Pending";
        if ("answered".equals(status)) return "✓ Answered";
        if ("no-answer".equals(status)) return "✕ No answer";
        if ("voicemail".equals(status)) return "◐ Voicemail";
        if ("callback".equals(status)) return "↻ Callback";
        if ("skipped".equals(status)) return "⏭ Skipped";
        return "Pending";
    }

    private static class ViewHolder {
        TextView tvPosition;
        TextView tvName;
        TextView tvPhone;
        TextView tvStatus;
        ImageView ivNote;
        View ivStatusDot;

        ViewHolder(View view) {
            tvPosition = view.findViewById(R.id.tvPosition);
            tvName = view.findViewById(R.id.tvName);
            tvPhone = view.findViewById(R.id.tvPhone);
            tvStatus = view.findViewById(R.id.tvStatus);
            ivNote = view.findViewById(R.id.ivNote);
            ivStatusDot = view.findViewById(R.id.ivStatusDot);
        }
    }
}