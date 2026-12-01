package com.planner.aialarm.ui

import android.graphics.Paint
import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.RecyclerView
import com.planner.aialarm.data.AlarmTask
import com.planner.aialarm.databinding.ItemAlarmBinding

class AlarmAdapter(
    private val onToggleAlarm: (AlarmTask, Boolean) -> Unit,
    private val onTapMarkDone: (AlarmTask) -> Unit
) : RecyclerView.Adapter<AlarmAdapter.VH>() {

    private val items = mutableListOf<AlarmTask>()

    fun submitList(newItems: List<AlarmTask>) {
        items.clear()
        items.addAll(newItems)
        notifyDataSetChanged()
    }

    inner class VH(val b: ItemAlarmBinding) : RecyclerView.ViewHolder(b.root)

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
        val b = ItemAlarmBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return VH(b)
    }

    override fun getItemCount(): Int = items.size

    override fun onBindViewHolder(holder: VH, position: Int) {
        val item = items[position]
        with(holder.b) {
            tvTime.text = item.time24
            tvTaskTitle.text = item.title
            tvMessage.text = item.message

            val slotType = if (item.isFixed) "FIXED" else "AI SLOT"
            tvTag.text = if (item.completed) "$slotType • DONE" else "$slotType • TAP TO MARK DONE"

            val alpha = if (item.enabled && !item.completed) 1.0f else 0.45f
            tvTime.alpha = alpha
            tvTaskTitle.alpha = alpha
            tvMessage.alpha = alpha

            tvTaskTitle.paintFlags = if (item.completed) {
                tvTaskTitle.paintFlags or Paint.STRIKE_THRU_TEXT_FLAG
            } else {
                tvTaskTitle.paintFlags and Paint.STRIKE_THRU_TEXT_FLAG.inv()
            }

            swAlarm.setOnCheckedChangeListener(null)
            swAlarm.isChecked = item.enabled && !item.completed
            swAlarm.setOnCheckedChangeListener { _, isChecked ->
                item.enabled = isChecked
                if (isChecked) item.completed = false
                onToggleAlarm(item, isChecked)
                notifyItemChanged(holder.bindingAdapterPosition)
            }

            root.setOnClickListener {
                onTapMarkDone(item)
                notifyItemChanged(holder.bindingAdapterPosition)
            }
        }
    }
}
