package app.habitfocus2027.ui

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.RecyclerView
import app.habitfocus2027.R
import app.habitfocus2027.data.DailyWinEntity
import app.habitfocus2027.data.HabitEntity
import app.habitfocus2027.databinding.ItemHabitBinding
import app.habitfocus2027.databinding.ItemWinBinding
import java.util.Locale

data class HabitUiItem(
    val habit: HabitEntity,
    val completedOnSelectedDate: Boolean
)

class HabitAdapter(
    private val onToggle: (HabitUiItem) -> Unit,
    private val onEdit: (HabitEntity) -> Unit,
    private val onMoveUp: (Int) -> Unit,
    private val onMoveDown: (Int) -> Unit
) : RecyclerView.Adapter<HabitAdapter.VH>() {

    private var items: List<HabitUiItem> = emptyList()
    private var showingArchived: Boolean = false

    fun submit(newItems: List<HabitUiItem>, archived: Boolean) {
        items = newItems
        showingArchived = archived
        notifyDataSetChanged()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
        val binding = ItemHabitBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return VH(binding)
    }

    override fun onBindViewHolder(holder: VH, position: Int) {
        val item = items[position]
        val h = item.habit
        val ctx = holder.itemView.context

        holder.b.tvHabitTitle.text = h.title
        val metaParts = mutableListOf<String>()
        if (h.currentStreak > 0) metaParts.add("${h.currentStreak}d calm streak")
        if (h.bestStreak > 0) metaParts.add("best ${h.bestStreak}d")
        metaParts.add("${h.totalCompletions} total")
        if (h.reminderEnabled && !h.archived) {
            metaParts.add(String.format(Locale.US, "%02d:%02d", h.reminderHour, h.reminderMinute))
        }
        holder.b.tvHabitMeta.text = metaParts.joinToString(" • ")

        val accent = ContextCompat.getColor(ctx, R.color.accent)
        val muted = ContextCompat.getColor(ctx, R.color.text_muted)
        val primary = ContextCompat.getColor(ctx, R.color.text_primary)

        holder.b.btnCheck.setColorFilter(if (item.completedOnSelectedDate) accent else muted)
        holder.b.tvHabitTitle.setTextColor(if (item.completedOnSelectedDate) accent else primary)
        holder.b.btnCheck.alpha = if (showingArchived) 0.4f else 1f
        holder.b.btnCheck.isEnabled = !showingArchived

        holder.b.btnCheck.setOnClickListener { onToggle(item) }
        holder.b.habitContent.setOnClickListener { onEdit(h) }

        val showArrows = !showingArchived && items.size > 1
        holder.b.btnMoveUp.visibility = if (showArrows && position > 0) View.VISIBLE else View.INVISIBLE
        holder.b.btnMoveDown.visibility = if (showArrows && position < items.lastIndex) View.VISIBLE else View.INVISIBLE
        holder.b.btnMoveUp.setOnClickListener { onMoveUp(holder.bindingAdapterPosition) }
        holder.b.btnMoveDown.setOnClickListener { onMoveDown(holder.bindingAdapterPosition) }
    }

    override fun getItemCount(): Int = items.size

    class VH(val b: ItemHabitBinding) : RecyclerView.ViewHolder(b.root)
}

class WinAdapter(
    private val onClick: (DailyWinEntity) -> Unit
) : RecyclerView.Adapter<WinAdapter.VH>() {

    private var items: List<DailyWinEntity> = emptyList()

    fun submit(newItems: List<DailyWinEntity>) {
        items = newItems
        notifyDataSetChanged()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
        val binding = ItemWinBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return VH(binding)
    }

    override fun onBindViewHolder(holder: VH, position: Int) {
        val w = items[position]
        holder.b.tvWinDate.text = w.dateIso
        holder.b.tvWinText.text = w.text
        holder.itemView.setOnClickListener { onClick(w) }
    }

    override fun getItemCount(): Int = items.size

    class VH(val b: ItemWinBinding) : RecyclerView.ViewHolder(b.root)
}
