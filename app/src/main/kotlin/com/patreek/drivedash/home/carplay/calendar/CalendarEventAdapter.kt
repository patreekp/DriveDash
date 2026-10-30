package com.patreek.drivedash.home.carplay.calendar

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.RecyclerView
import com.patreek.drivedash.R
import com.patreek.drivedash.databinding.ItemCalendarEventBinding
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class CalendarEventAdapter : RecyclerView.Adapter<CalendarEventAdapter.ViewHolder>() {

    private var events: List<CalendarEvent> = emptyList()
    private val timeFormat = SimpleDateFormat("HH:mm", Locale.getDefault())

    fun submitList(items: List<CalendarEvent>) {
        events = items
        notifyDataSetChanged() // lista piccola (eventi di un giorno), refresh pieno accettabile
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val binding = ItemCalendarEventBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return ViewHolder(binding)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) = holder.bind(events[position])

    override fun getItemCount(): Int = events.size

    inner class ViewHolder(private val binding: ItemCalendarEventBinding) :
        RecyclerView.ViewHolder(binding.root) {

        fun bind(event: CalendarEvent) {
            binding.eventTitle.text = event.title.ifEmpty {
                binding.root.context.getString(R.string.calendar_untitled_event)
            }
            binding.eventColorBar.setBackgroundColor(event.color)

            if (event.allDay) {
                binding.eventStartTime.text = binding.root.context.getString(R.string.calendar_all_day)
                binding.eventEndTime.text = ""
            } else {
                binding.eventStartTime.text = timeFormat.format(Date(event.startMillis))
                binding.eventEndTime.text = timeFormat.format(Date(event.endMillis))
            }
        }
    }
}
