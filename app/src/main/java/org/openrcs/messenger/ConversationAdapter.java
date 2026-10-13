// SPDX-License-Identifier: Apache-2.0
package org.openrcs.messenger;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import java.text.DateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;

/** Minimal conversation rows: snippet + timestamp. Contact names need READ_CONTACTS lookup (B follow-up). */
public class ConversationAdapter extends RecyclerView.Adapter<ConversationAdapter.Holder> {

    public interface OnOpen {
        void open(long threadId);
    }

    private final OnOpen onOpen;
    private final List<ConversationStore.ConversationRow> rows = new ArrayList<>();

    public ConversationAdapter(OnOpen onOpen) {
        this.onOpen = onOpen;
    }

    public void setRows(List<ConversationStore.ConversationRow> next) {
        rows.clear();
        rows.addAll(next);
        notifyDataSetChanged();
    }

    static class Holder extends RecyclerView.ViewHolder {
        final TextView title;

        Holder(View itemView) {
            super(itemView);
            title = itemView.findViewById(R.id.title);
        }
    }

    @NonNull
    @Override
    public Holder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(parent.getContext())
                .inflate(R.layout.item_conversation, parent, false);
        return new Holder(view);
    }

    @Override
    public void onBindViewHolder(@NonNull Holder holder, int position) {
        ConversationStore.ConversationRow row = rows.get(position);
        String when = DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT)
                .format(new Date(row.dateMillis));
        holder.title.setText((row.snippet == null ? "" : row.snippet) + "\n" + when);
        holder.itemView.setOnClickListener(v -> onOpen.open(row.threadId));
    }

    @Override
    public int getItemCount() {
        return rows.size();
    }
}
