package com.agriquest.ui.viewmodel

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.CreationExtras
import com.agriquest.data.remote.LeafDetectorApi
import com.agriquest.data.repository.AgriQuestRepositoryImpl
import com.agriquest.domain.model.Achievement
import com.agriquest.domain.model.ActuatorState
import com.agriquest.domain.model.AgroQuizQuestion
import com.agriquest.domain.model.AiScanResult
import com.agriquest.domain.model.ConnectionState
import com.agriquest.domain.model.ConnectionStatus
import com.agriquest.domain.model.JournalCategory
import com.agriquest.domain.model.JournalEntry
import com.agriquest.domain.model.PlantAvatar
import com.agriquest.domain.model.PlantSource
import com.agriquest.domain.model.Quest
import com.agriquest.domain.model.TelemetryData
import com.agriquest.domain.model.CommandStatus
import com.agriquest.domain.model.WateringStatus
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.receiveAsFlow
import com.agriquest.domain.repository.AgriQuestRepository
import com.agriquest.ui.state.AgriQuestUiState
import com.agriquest.ui.state.LeafScanState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.flow.map
import com.agriquest.ui.components.DiscoveredBleDevice
import kotlinx.coroutines.launch
import java.io.IOException
import java.net.ConnectException
import java.net.NoRouteToHostException
import java.net.SocketTimeoutException
import java.net.UnknownHostException

/**
 * ViewModel managing state management, user actions, leveling progression, and notification side effects.
 */
class AgriQuestViewModel(
    private val repository: AgriQuestRepository = AgriQuestRepositoryImpl()
) : ViewModel() {
    val discoveredDevices: StateFlow<List<DiscoveredBleDevice>> =
        ((repository as? AgriQuestRepositoryImpl)?.discoveredDevices ?: MutableStateFlow(emptyList()))
            .map { devices -> devices.map { DiscoveredBleDevice(it.deviceName, it.macAddress, it.serviceUuid, it.rssi) } }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    /** Outfits bought and worn (points = all XP earned minus points spent). */
    val wardrobe: StateFlow<com.agriquest.domain.model.Wardrobe> =
        (repository as? AgriQuestRepositoryImpl)?.wardrobe ?: MutableStateFlow(com.agriquest.domain.model.Wardrobe())

    fun buyOutfit(outfitId: String) {
        viewModelScope.launch {
            val message = (repository as? AgriQuestRepositoryImpl)?.buyOutfit(outfitId) ?: "The outfit shop needs an account."
            _notificationEvents.emit(message)
        }
    }

    fun toggleOutfit(outfitId: String) {
        viewModelScope.launch { (repository as? AgriQuestRepositoryImpl)?.toggleOutfit(outfitId) }
    }

    // ------------------------------------------------------------------ statistics export

    private val _statsBusy = MutableStateFlow(false)
    val statsBusy: StateFlow<Boolean> = _statsBusy.asStateFlow()

    /** Builds the report and writes it as a PDF to [target] (a file the player chose with Android's Save dialog). */
    fun saveStats(context: Context, period: com.agriquest.domain.stats.StatsPeriod, target: Uri) {
        exportStats(period) { report ->
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                context.contentResolver.openOutputStream(target)?.use { com.agriquest.domain.stats.StatsPdfRenderer.render(report, it) }
                    ?: throw IOException("Couldn't open the file to save.")
            }
            _notificationEvents.emit("Statistics saved: ${report.fileName()}")
        }
    }

    /** Builds the report and opens Android's share sheet (email, Drive, messaging...). */
    fun shareStats(context: Context, period: com.agriquest.domain.stats.StatsPeriod) {
        exportStats(period) { report ->
            val file = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                val folder = java.io.File(context.cacheDir, "stats").apply { mkdirs() }
                folder.listFiles()?.forEach { it.delete() }   // keep only the latest export
                java.io.File(folder, report.fileName()).apply {
                    outputStream().use { com.agriquest.domain.stats.StatsPdfRenderer.render(report, it) }
                }
            }
            val uri = androidx.core.content.FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
            val send = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
                type = "application/pdf"
                putExtra(android.content.Intent.EXTRA_STREAM, uri)
                putExtra(android.content.Intent.EXTRA_SUBJECT, report.fileName())
                addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(android.content.Intent.createChooser(send, "Share statistics")
                .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }

    /** Suggested file name for the Save dialog. */
    fun statsFileName(period: com.agriquest.domain.stats.StatsPeriod): String {
        val name = uiState.value.plant.name.replace(Regex("[^A-Za-z0-9]+"), "-").trim('-').ifEmpty { "plant" }
        val date = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).format(java.util.Date())
        return "CUAIst_${name}_${period.label.lowercase().replace(' ', '-')}_$date.pdf"
    }

    private fun exportStats(period: com.agriquest.domain.stats.StatsPeriod,
                            deliver: suspend (com.agriquest.domain.stats.StatsReport) -> Unit) {
        if (_statsBusy.value) return
        val accountRepository = repository as? AgriQuestRepositoryImpl ?: return
        _statsBusy.value = true
        viewModelScope.launch {
            try {
                deliver(accountRepository.buildStatsReport(period))
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) { _notificationEvents.emit(e.message ?: "Couldn't create the statistics file.") }
            finally { _statsBusy.value = false }
        }
    }

    /** Finished missions and quizzes, shown as a "Congratulations!" dialog. */
    val rewards: Flow<com.agriquest.domain.model.Reward> =
        (repository as? AgriQuestRepositoryImpl)?.rewards ?: kotlinx.coroutines.flow.emptyFlow()

    /** null while loading, false until the player has entered the plant's age. */
    val plantAgeConfirmed: StateFlow<Boolean?> =
        (repository as? AgriQuestRepositoryImpl)?.plantAgeConfirmed ?: MutableStateFlow(true)

    fun confirmPlantAge(days: Int) {
        viewModelScope.launch {
            val ok = (repository as? AgriQuestRepositoryImpl)?.confirmPlantAge(days) ?: false
            _notificationEvents.emit(if (ok) "Got it! Your plant is $days day(s) old." else "Enter a number of days from 0 to 150.")
        }
    }

    // Fan and Light. On ESP32 hardware each tap sends a command, and fanOn/lightOn (which drive the
    // animation) change only after the ESP32 confirms it switched. In emulated mode they switch at once.
    private val _fanOn = MutableStateFlow(false)
    val fanOn: StateFlow<Boolean> = _fanOn.asStateFlow()
    private val _lightOn = MutableStateFlow(false)
    val lightOn: StateFlow<Boolean> = _lightOn.asStateFlow()
    /** Actuators ("fan", "light") with a command still waiting for the ESP32. */
    private val _actuatorsWaiting = MutableStateFlow<Set<String>>(emptySet())
    val actuatorsWaiting: StateFlow<Set<String>> = _actuatorsWaiting.asStateFlow()
    private val autoOffJobs = mutableMapOf<String, Job>()

    fun toggleFan() = switchActuator("fan", _fanOn)

    fun toggleLight() = switchActuator("light", _lightOn)

    private fun switchActuator(actuator: String, state: MutableStateFlow<Boolean>) {
        if (actuator in _actuatorsWaiting.value) return   // one command at a time per actuator
        val turnOn = !state.value
        _actuatorsWaiting.update { it + actuator }
        viewModelScope.launch {
            try {
                repository.switchActuator(actuator, if (turnOn) ACTUATOR_ON_SECONDS else 0).collect { status ->
                    when (status.phase) {
                        CommandStatus.Phase.DONE -> {
                            state.value = turnOn
                            scheduleAutoOff(actuator, state, turnOn)
                        }
                        CommandStatus.Phase.FAILED -> _notificationEvents.emit(status.message)
                        else -> Unit
                    }
                }
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) { _notificationEvents.emit(e.message ?: "The command could not be sent.") }
            finally { _actuatorsWaiting.update { it - actuator } }
        }
    }

    /** The ESP32 switches a timed command off by itself, so the animation stops at the same time. */
    private fun scheduleAutoOff(actuator: String, state: MutableStateFlow<Boolean>, on: Boolean) {
        autoOffJobs.remove(actuator)?.cancel()
        if (on) autoOffJobs[actuator] = viewModelScope.launch {
            delay(ACTUATOR_ON_SECONDS * 1000L)
            state.value = false
        }
    }

    private var pairingJob: Job? = null
    fun connectEsp32Device(macAddress: String, onPaired: () -> Unit = {}) {
        if (pairingJob?.isActive == true) return
        pairingJob = viewModelScope.launch {
            try {
                val accountRepository = repository as? AgriQuestRepositoryImpl
                    ?: throw IllegalStateException("Secure device pairing is unavailable.")
                accountRepository.pairEsp32Device(macAddress)
                _notificationEvents.emit("ESP32 ownership verified and paired to your plant.")
                onPaired()
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) { _notificationEvents.emit(e.message ?: "Secure pairing failed. Try physical pairing mode again.") }
        }
    }

    @Suppress("UNCHECKED_CAST")
    class Factory(
        private val repository: AgriQuestRepository
    ) : ViewModelProvider.Factory {

        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            if (modelClass.isAssignableFrom(AgriQuestViewModel::class.java)) {
                return AgriQuestViewModel(repository) as T
            }
            throw IllegalArgumentException("Unknown ViewModel class: ${modelClass.name}")
        }

        override fun <T : ViewModel> create(modelClass: Class<T>, extras: CreationExtras): T {
            return create(modelClass)
        }
    }

    // Notification / Toast UI event stream
    private val _notificationEvents = MutableSharedFlow<String>(extraBufferCapacity = 64)
    val notificationEvents: SharedFlow<String> = _notificationEvents.asSharedFlow()

    // Combined UI state flow for Jetpack Compose UI
    @Suppress("UNCHECKED_CAST")
    val uiState: StateFlow<AgriQuestUiState> = combine(
        repository.telemetryData,
        repository.plantAvatar,
        repository.activeQuest,
        repository.quests,
        repository.achievements,
        repository.plantSource,
        repository.connectionState,
        repository.actuatorState,
        repository.recentScans,
        repository.currentQuizQuestion,
        repository.isQuizCompletedToday,
        repository.selectedQuizOptionIndex,
        repository.isQuizAnswerCorrect,
        (repository as? AgriQuestRepositoryImpl)?.loginDays ?: MutableStateFlow(0)
    ) { flows: Array<Any?> ->
        AgriQuestUiState(
            telemetry = flows[0] as TelemetryData,
            plant = flows[1] as PlantAvatar,
            activeQuest = flows[2] as Quest,
            quests = flows[3] as List<Quest>,
            achievements = flows[4] as List<Achievement>,
            plantSource = flows[5] as PlantSource,
            connection = flows[6] as ConnectionState,
            actuator = flows[7] as ActuatorState,
            recentScans = flows[8] as List<AiScanResult>,
            currentQuizQuestion = flows[9] as AgroQuizQuestion,
            isQuizCompletedToday = flows[10] as Boolean,
            selectedQuizOptionIndex = flows[11] as Int,
            isQuizAnswerCorrect = flows[12] as Boolean?,
            loginDays = flows[13] as Int
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.Eagerly,
        initialValue = AgriQuestUiState()
    )

    // AI leaf scanner state (AI Diagnostics tab)
    private val _leafScanState = MutableStateFlow(LeafScanState())
    val leafScanState: StateFlow<LeafScanState> = _leafScanState.asStateFlow()
    private var wakeJob: Job? = null

    /** Progress of the last Water Plant request (null = none yet). Shown under the soil-moisture reading. */
    private val _wateringStatus = MutableStateFlow<WateringStatus?>(null)
    val wateringStatus: StateFlow<WateringStatus?> = _wateringStatus.asStateFlow()
    private var wateringJob: Job? = null

    /** One alert each time the soil dries below the threshold (re-arms once moisture is back to 50%). */
    data class DryAlert(val plantName: String, val moisturePercent: Int)
    private val _dryAlerts = Channel<DryAlert>(Channel.CONFLATED)
    val dryAlerts: Flow<DryAlert> = _dryAlerts.receiveAsFlow()

    init {
        repository.resetQuizState()
        checkAndResetMidnightQuests()
        watchForDrySoil()
    }

    private fun watchForDrySoil() {
        viewModelScope.launch {
            var armed = true
            repository.telemetryData.collect { telemetry ->
                val moisture = telemetry.soilMoisture
                if (!moisture.isFinite()) return@collect
                if (armed && telemetry.needsWatering) {
                    armed = false
                    _dryAlerts.trySend(DryAlert(repository.plantAvatar.value.name, moisture.toInt()))
                } else if (moisture >= DRY_ALERT_REARM_PERCENT) {
                    armed = true
                }
            }
        }
    }

    /** Water Plant button: only acts when the soil is actually dry and no request is in progress. */
    fun waterPlant(durationSeconds: Int = 5) {
        if (_wateringStatus.value?.isBusy == true) return
        if (!uiState.value.telemetry.needsWatering) {
            viewModelScope.launch { _notificationEvents.emit("The soil is moist enough; no watering needed yet.") }
            return
        }
        wateringJob?.cancel()   // only the "hide the last result" wait can still be running here
        _wateringStatus.value = WateringStatus(WateringStatus.Phase.SENDING, "Sending watering request...")  // blocks double taps
        wateringJob = viewModelScope.launch {
            try {
                repository.waterPlant(durationSeconds).collect { status ->
                    _wateringStatus.value = status
                    if (status.phase == WateringStatus.Phase.DONE || status.phase == WateringStatus.Phase.FAILED) {
                        _notificationEvents.emit(status.message)
                    }
                }
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) {
                _wateringStatus.value = WateringStatus(WateringStatus.Phase.FAILED, e.message ?: "Watering failed.")
            }
            delay(10_000)   // keep the result visible for a while, then hide it
            if (_wateringStatus.value?.isBusy == false) _wateringStatus.value = null
        }
    }

    /**
     * Action to check calendar date and reset midnight quests if a new calendar day has arrived.
     */
    fun checkAndResetMidnightQuests() {
        viewModelScope.launch {
            val wasReset = repository.checkAndResetMidnightQuests()
            if (wasReset) {
                _notificationEvents.emit("🌅 New Day! Daily quests updated for today!")
            }
        }
    }

    /**
     * Action to add XP points directly to user progression.
     */
    fun setSowingDate(date: String) {
        viewModelScope.launch {
            val saved = repository.setSowingDate(date)
            _notificationEvents.emit(if (saved) "Sowing date saved. Growth estimate updated." else "Enter a valid past or current date (YYYY-MM-DD).")
        }
    }

    fun addXp(amount: Int) {
        viewModelScope.launch {
            repository.addXp(amount)
            _notificationEvents.emit("⭐ +$amount XP earned!")
        }
    }

    /**
     * Action to claim quest reward by ID.
     */
    fun claimQuest(questId: String) {
        viewModelScope.launch {
            val quest = uiState.value.quests.find { it.id == questId }
            if (quest != null && !quest.isClaimed) {
                val allCompleted = repository.claimQuest(questId)
                val updatedPlant = repository.plantAvatar.value
                val newStreak = updatedPlant.streakDays
                // The quest itself is celebrated by the Congratulations dialog (see rewards).
                if (allCompleted) {
                    _notificationEvents.emit("All daily quests done! Care streak: $newStreak / 7 days 🔥")
                }
            }
        }
    }

    /**
     * Action to select plant telemetry source (Offline Emulated vs ESP32 Hardware).
     */
    fun setPlantSource(source: PlantSource) {
        viewModelScope.launch {
            repository.setPlantSource(source)
            _notificationEvents.emit("🌱 Telemetry Source switched to: ${source.displayName}")
        }
    }

    /**
     * Action to increment user care streak by 1 day.
     */
    fun incrementStreak() {
        viewModelScope.launch {
            repository.incrementStreak()
            val updatedPlant = repository.plantAvatar.value
            val newStreak = updatedPlant.streakDays
            val targetStreak = updatedPlant.targetStreakDays
            _notificationEvents.emit("🔥 Care Streak Progressed! $newStreak / $targetStreak Days")
        }
    }

    /**
     * Action to reset user care streak days to 0.
     */
    fun resetStreak() {
        viewModelScope.launch {
            repository.resetStreak()
            _notificationEvents.emit("🔄 Care streak reset to 0 days.")
        }
    }

    /**
     * Action to trigger water pump for specified duration (default 3s).
     */
    fun triggerPump(durationSeconds: Int = 3) {
        viewModelScope.launch {
            repository.triggerPump(durationSeconds) { message ->
                viewModelScope.launch {
                    _notificationEvents.emit(message)
                }
            }
        }
    }

    /**
     * Action to toggle fan mode (AUTO -> ON -> OFF -> AUTO).
     */
    fun toggleFanMode() {
        repository.toggleFanMode()
    }

    /**
     * Action to update telemetry sensor state (from BLE or simulator).
     */
    fun updateTelemetry(newData: TelemetryData) {
        repository.updateTelemetryFromBle(newData)
    }

    /**
     * Action to trigger TFLite AI diagnostic inference.
     */
    fun runAiDiagnostic() {
        viewModelScope.launch {
            val result = repository.runTfLiteDiagnostic()
            _notificationEvents.emit(result)
        }
    }

    /**
     * Wakes the AI Leaf Detector server in the background (called when the AI tab opens),
     * so it is likely awake by the time the user has taken a photo.
     */
    fun wakeAiServer() {
        if (_leafScanState.value.serverAwake || wakeJob?.isActive == true) return
        wakeJob = viewModelScope.launch {
            try {
                if (repository.wakeAiServer()) {
                    _leafScanState.update { it.copy(serverAwake = true) }
                }
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) { /* Wake is optional; scanning reports connection failures. */ }
        }
    }

    /**
     * Sends the leaf photo at [photo] to the AI Leaf Detector and publishes the result,
     * or a readable error, through [leafScanState]. Scans give no XP.
     */
    fun performCameraScan(photo: Uri, scanType: com.agriquest.domain.model.ScanType = com.agriquest.domain.model.ScanType.TOMATO_LEAF) {
        if (_leafScanState.value.isScanning) return
        viewModelScope.launch {
            _leafScanState.update { it.copy(isScanning = true, isSlow = false, error = null) }
            val slowNotice = launch {
                delay(SLOW_SCAN_NOTICE_MS)
                _leafScanState.update { it.copy(isSlow = true) }
            }
            try {
                val scanResult = repository.performCameraScan(photo, scanType)
                _leafScanState.update { it.copy(serverAwake = true, latestResult = scanResult) }
                _notificationEvents.emit("📸 AI Leaf Scan Complete: ${scanResult.title} (${scanResult.confidence})")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _leafScanState.update { it.copy(error = scanErrorMessage(e)) }
            } finally {
                slowNotice.cancel()
                _leafScanState.update { it.copy(isScanning = false, isSlow = false) }
            }
        }
    }

    /** Hides the last scan error. */
    fun dismissScanError() {
        _leafScanState.update { it.copy(error = null) }
    }

    private fun scanErrorMessage(e: Exception): String = when (e) {
        is UnknownHostException, is ConnectException, is NoRouteToHostException ->
            "No internet connection. Check your connection and try again."
        is SocketTimeoutException ->
            "The AI server took too long to answer. Please try again."
        is LeafDetectorApi.ServerException -> when (e.statusCode) {
            400, 413 -> e.message ?: "The server could not read that photo."
            401 -> "The AI server rejected the app's API key."
            else -> "The AI server had a problem (error ${e.statusCode}). Please try again."
        }
        is IOException -> e.message ?: "Could not scan that photo. Please try again."
        else -> "Something went wrong while scanning. Please try again."
    }

    /**
     * Helper to emit in-app toast / snackbar notification events.
     */
    fun showNotification(message: String) {
        viewModelScope.launch {
            _notificationEvents.emit(message)
        }
    }

    /**
     * Action to initiate BLE scan for ESP32 Hardware.
     */
    fun startEsp32BleScan() {
        repository.startEsp32BleScan()
    }

    /**
     * Action to add a new care log entry to plant journal.
     */
    fun addJournalEntry(note: String, category: JournalCategory = JournalCategory.WATERING) {
        viewModelScope.launch {
            val entry = JournalEntry(
                id = System.currentTimeMillis().toString(),
                date = java.text.SimpleDateFormat("MMM d, yyyy", java.util.Locale.getDefault()).format(java.util.Date()),
                note = note,
                category = category
            )
            repository.addJournalEntry(entry)
            _notificationEvents.emit("📖 Journal Note Added: \"$note\"")
        }
    }

    /**
     * Action to update hardware connection state.
     */
    fun setConnectionStatus(status: ConnectionStatus, deviceName: String = "ESP32") {
        repository.updateConnectionStatus(
            ConnectionState(
                deviceName = deviceName,
                status = status,
                statusText = when (status) {
                    ConnectionStatus.CONNECTED -> "Connected"
                    ConnectionStatus.CONNECTING -> "Connecting..."
                    ConnectionStatus.SCANNING -> "Scanning..."
                    ConnectionStatus.AWAITING_DEVICE -> "Awaiting Device"
                    ConnectionStatus.DISCONNECTED -> "Disconnected"
                }
            )
        )
    }

    /**
     * Action to submit daily quiz answer option index.
     * If selected option is correct: awards +10 XP, checks for level up, marks today's quiz completed in DataStore,
     * emits celebration toast "🎉 Correct! +10 XP Awarded!".
     * Returns answer result so UI displays correct/incorrect answer feedback and explanation.
     */
    suspend fun submitQuizAnswer(selectedOptionIndex: Int): Boolean {
        if (repository.isQuizCompletedToday.value) return false
        val isCorrect = repository.submitQuizAnswer(selectedOptionIndex)
        // A correct answer is celebrated by the Congratulations dialog (see rewards).
        return isCorrect
    }

    /**
     * Action to advance to the next question in the quiz pool.
     */
    fun nextQuizQuestion() {
        repository.nextQuizQuestion()
    }

    private companion object {
        /** After this long, the scanner explains that the server may be waking up. */
        const val SLOW_SCAN_NOTICE_MS = 6_000L

        /** The dry-soil alert fires again only after moisture has recovered to this level. */
        const val DRY_ALERT_REARM_PERCENT = 25f

        /** How long a Fan/Light "on" lasts before the ESP32 switches it off by itself (4 h). */
        const val ACTUATOR_ON_SECONDS = 4 * 60 * 60
    }
}
