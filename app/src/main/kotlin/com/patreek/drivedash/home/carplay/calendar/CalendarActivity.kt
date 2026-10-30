package com.patreek.drivedash.home.carplay.calendar

import android.Manifest
import android.content.pm.PackageManager
import android.os.Bundle
import android.view.View
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import com.patreek.drivedash.core.util.applyOrientationPreference
import com.patreek.drivedash.databinding.ActivityCalendarBinding
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Widget calendario CarPlay (vedi mockCarPlayCalendar.png): eventi di OGGI, sola lettura. */
class CalendarActivity : AppCompatActivity() {

    private lateinit var binding: ActivityCalendarBinding
    private val repository by lazy { CalendarRepository(this) }
    private val adapter = CalendarEventAdapter()

    private val requestCalendarPermission = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted -> if (granted) loadEvents() else showPermissionPlaceholder() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        applyOrientationPreference()
        binding = ActivityCalendarBinding.inflate(layoutInflater)
        setContentView(binding.root)

        binding.backButton.setOnClickListener { finish() }
        binding.eventList.layoutManager = LinearLayoutManager(this)
        binding.eventList.adapter = adapter
        binding.dateHeader.text = SimpleDateFormat("EEEE d MMMM", Locale.getDefault()).format(Date())
        binding.requestPermissionButton.setOnClickListener {
            requestCalendarPermission.launch(Manifest.permission.READ_CALENDAR)
        }

        if (hasCalendarPermission()) {
            loadEvents()
        } else {
            requestCalendarPermission.launch(Manifest.permission.READ_CALENDAR)
        }
    }

    private fun loadEvents() {
        showPermissionPlaceholder(show = false)
        lifecycleScope.launch {
            val events = repository.getTodayEvents()
            val allDayCount = events.count { it.allDay }
            val timedEvents = events.filterNot { it.allDay }

            binding.allDaySummary.visibility = if (allDayCount > 0) View.VISIBLE else View.GONE
            binding.allDaySummary.text = resources.getQuantityString(
                com.patreek.drivedash.R.plurals.calendar_all_day_events, allDayCount, allDayCount
            )

            val listItems = if (allDayCount > 0) events.filter { it.allDay } + timedEvents else timedEvents
            adapter.submitList(listItems)
            binding.noEventsLabel.visibility = if (listItems.isEmpty()) View.VISIBLE else View.GONE
            binding.eventList.visibility = if (listItems.isEmpty()) View.GONE else View.VISIBLE
        }
    }

    private fun showPermissionPlaceholder(show: Boolean = true) {
        binding.permissionPlaceholder.visibility = if (show) View.VISIBLE else View.GONE
        binding.eventList.visibility = if (show) View.GONE else binding.eventList.visibility
        binding.noEventsLabel.visibility = View.GONE
        binding.allDaySummary.visibility = View.GONE
    }

    private fun hasCalendarPermission(): Boolean =
        ContextCompat.checkSelfPermission(this, Manifest.permission.READ_CALENDAR) ==
            PackageManager.PERMISSION_GRANTED
}
