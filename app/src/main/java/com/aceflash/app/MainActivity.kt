package com.aceflash.app

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Outline
import android.graphics.Typeface
import android.os.Build
import android.os.Bundle
import android.view.HapticFeedbackConstants
import android.view.KeyEvent
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.aceflash.app.ble.Insta360BleClient
import com.aceflash.app.ble.Insta360Protocol
import com.aceflash.app.ble.ScannedCamera
import com.aceflash.app.databinding.ActivityMainBinding
import com.aceflash.app.databinding.ItemBleDeviceBinding
import com.aceflash.app.databinding.ItemTemplateCardBinding
import com.aceflash.app.flash.AppLanguage
import com.aceflash.app.flash.CameraOperatingMode
import com.aceflash.app.flash.FlashType
import com.aceflash.app.flash.ScreenBounceMode
import com.aceflash.app.flash.SyncOrder
import com.aceflash.app.service.AceFlashCoordinator
import com.aceflash.app.service.FlashAutomationService
import com.aceflash.app.service.FlashTemplate
import kotlinx.coroutines.launch

class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding
    private lateinit var coordinator: AceFlashCoordinator

    private var activeTab = 0 // 0 = Flash, 1 = Templates, 2 = Camera
    private var isAdvancedOpen = false
    private var isStandbyMode = false
    private var isSaveTemplateModalOpen = false
    private var isResetModalOpen = false
    private var selectedModalTag = "Night"
    private var suppressUiCallbacks = false
    private var lastHeroResId = 0
    private var pendingActionAfterBlePerm: (() -> Unit)? = null

    private val blePermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { grants ->
        val allOk = grants.values.all { it }
        if (allOk) {
            pendingActionAfterBlePerm?.invoke()
        } else {
            Toast.makeText(
                this,
                getString(R.string.toast_ble_perm),
                Toast.LENGTH_LONG
            ).show()
        }
        pendingActionAfterBlePerm = null
    }

    private val micPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            coordinator.updateSettings { it.copy(clapTriggerEnabled = true) }
            FlashAutomationService.startOrUpdate(this)
            refreshAllViews()
        } else {
            binding.swClapTrigger.isChecked = false
            Toast.makeText(
                this,
                getString(R.string.toast_mic_perm),
                Toast.LENGTH_SHORT
            ).show()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        window.statusBarColor = Color.TRANSPARENT
        window.navigationBarColor = Color.parseColor("#101114")

        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        coordinator = (application as AceFlashApp).coordinator
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        setupEdgeToEdgeInsets()
        setupHardwareClipping()
        setupVernierRanges()
        setupBackHandler()
        setupNavigation()
        setupFlashDeckControls()
        setupTemplateAndModalControls()
        setupCameraTabControls()
        setupAdvancedControls()
        observeState()

        if (savedInstanceState != null) {
            activeTab = savedInstanceState.getInt("state_active_tab", 0)
            isAdvancedOpen = savedInstanceState.getBoolean("state_adv_open", false)
            selectBottomTab(activeTab)
            if (isAdvancedOpen) {
                binding.panelAdvanced.visibility = View.VISIBLE
            }
        }

        syncControlsFromSettings()
        renderTemplateLists()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putInt("state_active_tab", activeTab)
        outState.putBoolean("state_adv_open", isAdvancedOpen)
    }

    private fun setupEdgeToEdgeInsets() {
        val baseHeaderTop = dp(12)
        val baseHeaderBottom = dp(12)
        val baseHeaderHoriz = dp(16)
        val baseNavHeight = dp(64)

        ViewCompat.setOnApplyWindowInsetsListener(binding.rootFrame) { _, insets ->
            val sys = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            val ime = insets.getInsets(WindowInsetsCompat.Type.ime())
            binding.topHeaderBar.setPadding(
                baseHeaderHoriz,
                sys.top + baseHeaderTop,
                baseHeaderHoriz,
                baseHeaderBottom
            )
            binding.templateContentRoot.setPadding(
                0,
                sys.top + dp(78),
                0,
                dp(28)
            )
            binding.cameraContentRoot.setPadding(
                0,
                sys.top + dp(78),
                0,
                dp(28)
            )
            binding.advHeaderBar.setPadding(
                baseHeaderHoriz,
                sys.top + baseHeaderTop,
                baseHeaderHoriz,
                dp(10)
            )
            binding.advFooterBar.setPadding(
                baseHeaderHoriz,
                dp(10),
                baseHeaderHoriz,
                sys.bottom + dp(12)
            )
            binding.modalSaveTemplate.setPadding(
                dp(20),
                sys.top + dp(24),
                dp(20),
                maxOf(sys.bottom, ime.bottom) + dp(24)
            )
            binding.dockedBottomNav.setPadding(dp(12), 0, dp(12), sys.bottom)
            binding.dockedBottomNav.layoutParams = binding.dockedBottomNav.layoutParams.apply {
                height = baseNavHeight + sys.bottom
            }
            insets
        }
    }

    private fun setupHardwareClipping() {
        // Bottom 32dp rounded hero stage (exact AI Studio rounded-b-[32px])
        val cornerPx = dp(32).toFloat()
        binding.heroStageContainer.outlineProvider = object : ViewOutlineProvider() {
            override fun getOutline(view: View, outline: Outline) {
                outline.setRoundRect(0, -cornerPx.toInt(), view.width, view.height, cornerPx)
            }
        }
        binding.heroStageContainer.clipToOutline = true

        // Perfect circular Fresnel optical emitter bezel
        binding.boxFresnelOrb.outlineProvider = object : ViewOutlineProvider() {
            override fun getOutline(view: View, outline: Outline) {
                outline.setOval(0, 0, view.width, view.height)
            }
        }
        binding.boxFresnelOrb.clipToOutline = true
    }

    private fun setupVernierRanges() {
        binding.vernierBlipDuration.apply {
            minValue = 30
            maxValue = 1200
            stepSize = 10
        }
        binding.vernierStrobeCount.apply {
            minValue = 2
            maxValue = 12
            stepSize = 1
        }
        binding.vernierStrobeGap.apply {
            minValue = 40
            maxValue = 400
            stepSize = 10
        }
        binding.vernierClapSensitivity.apply {
            minValue = 20
            maxValue = 95
            stepSize = 5
        }
        binding.vernierIntervalSec.apply {
            minValue = 3
            maxValue = 30
            stepSize = 1
        }
        binding.vernierSyncOffset.apply {
            minValue = 0
            maxValue = 500
            stepSize = 10
        }
    }

    private fun setupBackHandler() {
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                when {
                    isSaveTemplateModalOpen -> closeSaveTemplateModal()
                    isResetModalOpen -> closeResetModal()
                    isStandbyMode -> setStandbyMode(false)
                    isAdvancedOpen -> setAdvancedPanelOpen(false)
                    activeTab != 0 -> selectBottomTab(0)
                    else -> {
                        isEnabled = false
                        onBackPressedDispatcher.onBackPressed()
                    }
                }
            }
        })
    }

    private fun setupNavigation() {
        binding.navTabFlash.setOnClickListener {
            hapticClick(it)
            selectBottomTab(0)
        }
        binding.navTabTemplate.setOnClickListener {
            hapticClick(it)
            selectBottomTab(1)
        }
        binding.navTabCamera.setOnClickListener {
            hapticClick(it)
            selectBottomTab(2)
        }
        binding.headerStatusTap.setOnClickListener {
            hapticClick(it)
            selectBottomTab(2)
        }

        binding.btnOpenAdvanced.setOnClickListener {
            hapticClick(it)
            setAdvancedPanelOpen(true)
        }
        binding.btnCloseAdvanced.setOnClickListener {
            hapticClick(it)
            setAdvancedPanelOpen(false)
        }

        binding.btnStandbyMode.setOnClickListener {
            hapticClick(it)
            setStandbyMode(true)
        }
        binding.layoutStandbyOverlay.setOnClickListener {
            hapticClick(it)
            setStandbyMode(false)
        }

        // Dynamic glassmorphic header backdrop when scrolling past hero edge
        val scrollThreshold = dp(24)
        binding.panelFlash.setOnScrollChangeListener { _, _, scrollY, _, _ ->
            updateHeaderScrollStyle(scrollY > scrollThreshold)
        }
        binding.panelTemplate.setOnScrollChangeListener { _, _, scrollY, _, _ ->
            updateHeaderScrollStyle(scrollY > scrollThreshold)
        }
        binding.panelCamera.setOnScrollChangeListener { _, _, scrollY, _, _ ->
            updateHeaderScrollStyle(scrollY > scrollThreshold)
        }
    }

    private fun updateHeaderScrollStyle(scrolled: Boolean) {
        if (scrolled) {
            binding.topHeaderBar.setBackgroundColor(Color.parseColor("#EC090A0D"))
        } else {
            binding.topHeaderBar.setBackgroundResource(R.drawable.bg_hero_scrim_top)
        }
    }

    private fun selectBottomTab(index: Int) {
        activeTab = index
        binding.panelFlash.visibility = if (index == 0) View.VISIBLE else View.GONE
        binding.panelTemplate.visibility = if (index == 1) View.VISIBLE else View.GONE
        binding.panelCamera.visibility = if (index == 2) View.VISIBLE else View.GONE
        updateHeaderScrollStyle(false)

        // Reset all 3 tab indicators first
        binding.pillNavFlash.background = null
        binding.ivNavFlash.imageTintList = ColorStateList.valueOf(getColor(R.color.text_muted))
        binding.tvNavFlash.setTextColor(getColor(R.color.text_muted))
        binding.tvNavFlash.setTypeface(null, Typeface.NORMAL)

        binding.pillNavTemplate.background = null
        binding.ivNavTemplate.imageTintList = ColorStateList.valueOf(getColor(R.color.text_muted))
        binding.tvNavTemplate.setTextColor(getColor(R.color.text_muted))
        binding.tvNavTemplate.setTypeface(null, Typeface.NORMAL)

        binding.pillNavCamera.background = null
        binding.ivNavCamera.imageTintList = ColorStateList.valueOf(getColor(R.color.text_muted))
        binding.tvNavCamera.setTextColor(getColor(R.color.text_muted))
        binding.tvNavCamera.setTypeface(null, Typeface.NORMAL)

        when (index) {
            0 -> {
                binding.panelFlash.scrollTo(0, 0)
                binding.pillNavFlash.setBackgroundResource(R.drawable.bg_nav_indicator_flash)
                binding.ivNavFlash.imageTintList = ColorStateList.valueOf(getColor(R.color.accent_flash))
                binding.tvNavFlash.setTextColor(getColor(R.color.text_primary))
                binding.tvNavFlash.setTypeface(null, Typeface.BOLD)
            }
            1 -> {
                binding.panelTemplate.scrollTo(0, 0)
                binding.pillNavTemplate.setBackgroundResource(R.drawable.bg_nav_indicator_flash)
                binding.ivNavTemplate.imageTintList = ColorStateList.valueOf(getColor(R.color.accent_flash))
                binding.tvNavTemplate.setTextColor(getColor(R.color.text_primary))
                binding.tvNavTemplate.setTypeface(null, Typeface.BOLD)
                updateTemplateSnapshotUi()
                renderTemplateLists()
            }
            else -> {
                binding.panelCamera.scrollTo(0, 0)
                binding.pillNavCamera.setBackgroundResource(R.drawable.bg_nav_indicator_cam)
                binding.ivNavCamera.imageTintList = ColorStateList.valueOf(getColor(R.color.accent_ble))
                binding.tvNavCamera.setTextColor(getColor(R.color.text_primary))
                binding.tvNavCamera.setTypeface(null, Typeface.BOLD)
            }
        }
    }

    private fun setAdvancedPanelOpen(open: Boolean) {
        isAdvancedOpen = open
        if (open) {
            syncControlsFromSettings()
            binding.panelAdvanced.visibility = View.VISIBLE
            binding.panelAdvanced.alpha = 0f
            binding.panelAdvanced.translationX = dp(36).toFloat()
            binding.panelAdvanced.animate()
                .alpha(1f)
                .translationX(0f)
                .setDuration(190L)
                .start()
        } else {
            binding.panelAdvanced.visibility = View.GONE
        }
    }

    private fun setStandbyMode(enabled: Boolean) {
        isStandbyMode = enabled
        binding.layoutStandbyOverlay.visibility = if (enabled) View.VISIBLE else View.GONE
        applyWindowBrightness(coordinator.flashController.state.value.screenBounceActive)
        updateStandbyText()
    }

    private fun applyWindowBrightness(screenBounce: ScreenBounceMode) {
        val lp = window.attributes
        lp.screenBrightness = when {
            screenBounce != ScreenBounceMode.OFF -> 1.0f
            isStandbyMode -> 0.01f
            else -> WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
        }
        window.attributes = lp
    }

    private fun setupFlashDeckControls() {
        // 3-Way Camera Mode Detent Rail
        binding.segModePhoto.setOnClickListener {
            hapticClick(it)
            coordinator.selectCameraMode(CameraOperatingMode.PHOTO_BLIP)
            syncControlsFromSettings()
        }
        binding.segModeVideo.setOnClickListener {
            hapticClick(it)
            coordinator.selectCameraMode(CameraOperatingMode.VIDEO_FILL)
            syncControlsFromSettings()
        }
        binding.segModeAuto.setOnClickListener {
            hapticClick(it)
            coordinator.selectCameraMode(CameraOperatingMode.AUTO)
            syncControlsFromSettings()
        }

        // Shutter Actuator Deck
        binding.btnFirePhoto.setOnClickListener {
            hapticClick(it)
            coordinator.triggerAutoPhotoFlashSync("StudioBtn")
        }
        binding.btnTestFlash.setOnClickListener {
            hapticClick(it)
            coordinator.fireTestFlash()
        }
        binding.btnTorchOverride.setOnClickListener {
            hapticClick(it)
            coordinator.toggleManualTorch()
        }

        // 2x3 Machined Gaya Kilat Preset Keypad
        binding.tileFlashSnap.setOnClickListener { chooseFlashTile(it, FlashType.SNAP_BLIP) }
        binding.tileFlashTtl.setOnClickListener { chooseFlashTile(it, FlashType.TTL_DOUBLE) }
        binding.tileFlashRedEye.setOnClickListener { chooseFlashTile(it, FlashType.RED_EYE) }
        binding.tileFlashStrobe.setOnClickListener { chooseFlashTile(it, FlashType.STROBE_MULTI) }
        binding.tileFlashSoftFade.setOnClickListener { chooseFlashTile(it, FlashType.SOFT_FADE) }
        binding.tileFlashNightHdr.setOnClickListener { chooseFlashTile(it, FlashType.NIGHT_HDR) }

        // Blip Duration Vernier Slider + Steppers + Quick Detents
        binding.vernierBlipDuration.onValueChanged = { v, fromUser ->
            if (!suppressUiCallbacks && fromUser) {
                coordinator.updateSettings { it.copy(blipDurationMs = v.toLong()) }
                refreshAllViews()
            }
        }
        binding.btnBlipMinus.setOnClickListener {
            hapticTick(it)
            val next = (coordinator.settings.value.blipDurationMs - 10L).coerceAtLeast(30L)
            coordinator.updateSettings { s -> s.copy(blipDurationMs = next) }
            syncControlsFromSettings()
        }
        binding.btnBlipPlus.setOnClickListener {
            hapticTick(it)
            val next = (coordinator.settings.value.blipDurationMs + 10L).coerceAtMost(1200L)
            coordinator.updateSettings { s -> s.copy(blipDurationMs = next) }
            syncControlsFromSettings()
        }
        binding.quickDur120.setOnClickListener { setQuickDuration(it, 120L) }
        binding.quickDur240.setOnClickListener { setQuickDuration(it, 240L) }
        binding.quickDur500.setOnClickListener { setQuickDuration(it, 500L) }

        // Strobe Extra Vernier Controls + Steppers
        binding.vernierStrobeCount.onValueChanged = { v, fromUser ->
            if (!suppressUiCallbacks && fromUser) {
                coordinator.updateSettings { it.copy(strobeCount = v) }
                refreshAllViews()
            }
        }
        binding.btnStrobeCountMinus.setOnClickListener {
            hapticTick(it)
            val next = (coordinator.settings.value.strobeCount - 1).coerceAtLeast(2)
            coordinator.updateSettings { s -> s.copy(strobeCount = next) }
            syncControlsFromSettings()
        }
        binding.btnStrobeCountPlus.setOnClickListener {
            hapticTick(it)
            val next = (coordinator.settings.value.strobeCount + 1).coerceAtMost(12)
            coordinator.updateSettings { s -> s.copy(strobeCount = next) }
            syncControlsFromSettings()
        }

        binding.vernierStrobeGap.onValueChanged = { v, fromUser ->
            if (!suppressUiCallbacks && fromUser) {
                coordinator.updateSettings { it.copy(strobeGapMs = v.toLong()) }
                refreshAllViews()
            }
        }
        binding.btnStrobeGapMinus.setOnClickListener {
            hapticTick(it)
            val next = (coordinator.settings.value.strobeGapMs - 10L).coerceAtLeast(40L)
            coordinator.updateSettings { s -> s.copy(strobeGapMs = next) }
            syncControlsFromSettings()
        }
        binding.btnStrobeGapPlus.setOnClickListener {
            hapticTick(it)
            val next = (coordinator.settings.value.strobeGapMs + 10L).coerceAtMost(400L)
            coordinator.updateSettings { s -> s.copy(strobeGapMs = next) }
            syncControlsFromSettings()
        }

        // 10-Cell Illuminated Xenon Power Matrix + Steppers
        binding.powerMatrixBar.onPowerChanged = { pct, fromUser ->
            if (!suppressUiCallbacks && fromUser) {
                applyContextualPower(pct)
            }
        }
        binding.btnPowerMinus.setOnClickListener {
            if (!coordinator.flashController.state.value.supportsVariableStrength) return@setOnClickListener
            hapticTick(it)
            val cur = activePowerPercent()
            applyContextualPower((cur - 10).coerceAtLeast(10))
            syncControlsFromSettings()
        }
        binding.btnPowerPlus.setOnClickListener {
            if (!coordinator.flashController.state.value.supportsVariableStrength) return@setOnClickListener
            hapticTick(it)
            val cur = activePowerPercent()
            applyContextualPower((cur + 10).coerceAtMost(100))
            syncControlsFromSettings()
        }

        // Softbox Swatch Keys
        binding.swatchBounceOff.setOnClickListener { setBounceMode(it, ScreenBounceMode.OFF) }
        binding.swatchBounceWhite.setOnClickListener { setBounceMode(it, ScreenBounceMode.WHITE) }
        binding.swatchBounceWarm.setOnClickListener { setBounceMode(it, ScreenBounceMode.WARM) }

        // Pemicu Otomatis Switches & Expandable Controls
        binding.swReactiveKeyFlash.setOnCheckedChangeListener { v, checked ->
            if (!suppressUiCallbacks) {
                hapticClick(v)
                coordinator.updateSettings {
                    it.copy(reactiveKeyFlashEnabled = checked, autoVideoFillEnabled = checked)
                }
                refreshAllViews()
            }
        }

        binding.swVolumeTrigger.setOnCheckedChangeListener { v, checked ->
            if (!suppressUiCallbacks) {
                hapticClick(v)
                coordinator.updateSettings { it.copy(volumeTriggerEnabled = checked) }
            }
        }

        binding.swClapTrigger.setOnCheckedChangeListener { v, checked ->
            if (suppressUiCallbacks) return@setOnCheckedChangeListener
            hapticClick(v)
            binding.layoutAudioMeter.visibility = if (checked) View.VISIBLE else View.GONE
            if (checked) {
                val hasMic = ContextCompat.checkSelfPermission(
                    this,
                    Manifest.permission.RECORD_AUDIO
                ) == PackageManager.PERMISSION_GRANTED
                if (hasMic) {
                    coordinator.updateSettings { it.copy(clapTriggerEnabled = true) }
                    FlashAutomationService.startOrUpdate(this)
                } else {
                    micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                }
            } else {
                coordinator.updateSettings { it.copy(clapTriggerEnabled = false) }
            }
        }

        binding.btnTestClap.setOnClickListener {
            hapticClick(it)
            coordinator.triggerAutoPhotoFlashSync("UjiTepuk")
        }

        binding.vernierClapSensitivity.onValueChanged = { v, fromUser ->
            if (!suppressUiCallbacks && fromUser) {
                coordinator.updateSettings { it.copy(clapSensitivity = v) }
                refreshAllViews()
            }
        }

        binding.swIntervalTrigger.setOnCheckedChangeListener { v, checked ->
            if (suppressUiCallbacks) return@setOnCheckedChangeListener
            hapticClick(v)
            binding.layoutIntervalConfig.visibility = if (checked) View.VISIBLE else View.GONE
            coordinator.updateSettings { it.copy(intervalEnabled = checked) }
            if (checked) FlashAutomationService.startOrUpdate(this)
            refreshAllViews()
        }

        binding.vernierIntervalSec.onValueChanged = { v, fromUser ->
            if (!suppressUiCallbacks && fromUser) {
                coordinator.updateSettings { it.copy(intervalSec = v) }
                refreshAllViews()
            }
        }

        // Quick Settings Bar at bottom of Flash Deck
        binding.btnQuickSaveFlash.setOnClickListener {
            hapticClick(it)
            coordinator.saveCurrentSettingsExplicitly()
        }
        binding.btnQuickTemplateFlash.setOnClickListener {
            hapticClick(it)
            openSaveTemplateModal()
        }
        binding.btnQuickResetFlash.setOnClickListener {
            hapticClick(it)
            openResetModal()
        }
    }

    private fun setupTemplateAndModalControls() {
        binding.btnOpenSaveTemplateModal.setOnClickListener {
            hapticClick(it)
            openSaveTemplateModal()
        }
        binding.btnResetFromTemplateTab.setOnClickListener {
            hapticClick(it)
            openResetModal()
        }

        // Save Template Modal
        binding.modalSaveTemplate.setOnClickListener { closeSaveTemplateModal() }
        binding.cardModalSaveTemplate.setOnClickListener { /* keep modal open when tapping card */ }
        binding.btnCancelSaveTemplate.setOnClickListener {
            hapticClick(it)
            closeSaveTemplateModal()
        }
        binding.btnConfirmSaveTemplate.setOnClickListener {
            hapticClick(it)
            submitSaveTemplate()
        }
        binding.etTemplateName.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_DONE) {
                submitSaveTemplate()
                true
            } else {
                false
            }
        }

        binding.tagMalam.setOnClickListener { hapticClick(it); selectModalTag(getString(R.string.tag_night)) }
        binding.tagIndoor.setOnClickListener { hapticClick(it); selectModalTag(getString(R.string.tag_indoor)) }
        binding.tagOutdoor.setOnClickListener { hapticClick(it); selectModalTag(getString(R.string.tag_outdoor)) }
        binding.tagVideo.setOnClickListener { hapticClick(it); selectModalTag(getString(R.string.tag_video)) }
        binding.tagKreatif.setOnClickListener { hapticClick(it); selectModalTag(getString(R.string.tag_creative)) }

        // Confirm Reset Modal
        binding.modalConfirmReset.setOnClickListener { closeResetModal() }
        binding.cardModalConfirmReset.setOnClickListener { /* keep modal open */ }
        binding.btnCancelReset.setOnClickListener {
            hapticClick(it)
            closeResetModal()
        }
        binding.btnConfirmReset.setOnClickListener {
            hapticClick(it)
            coordinator.resetToDefaults()
            syncControlsFromSettings()
            renderTemplateLists()
            closeResetModal()
        }
    }

    private fun openSaveTemplateModal() {
        val s = coordinator.settings.value
        selectedModalTag = when {
            s.cameraMode == CameraOperatingMode.VIDEO_FILL -> getString(R.string.tag_video)
            s.flashType == FlashType.STROBE_MULTI -> getString(R.string.tag_creative)
            s.flashType == FlashType.SOFT_FADE -> getString(R.string.tag_indoor)
            else -> getString(R.string.tag_night)
        }
        updateModalTagUi()
        binding.tvModalTplPreview.text =
            FlashTemplate.fromSettings("Preview", selectedModalTag, s).summarySpec(coordinator.isIndonesian())
        binding.etTemplateName.setText("")
        isSaveTemplateModalOpen = true
        binding.modalSaveTemplate.visibility = View.VISIBLE
        binding.modalSaveTemplate.alpha = 0f
        binding.modalSaveTemplate.animate().alpha(1f).setDuration(150L).start()
        binding.etTemplateName.requestFocus()
    }

    private fun closeSaveTemplateModal() {
        isSaveTemplateModalOpen = false
        hideKeyboard()
        binding.modalSaveTemplate.visibility = View.GONE
    }

    private fun submitSaveTemplate() {
        val rawName = binding.etTemplateName.text?.toString()?.trim().orEmpty()
        if (rawName.isEmpty()) {
            hapticTick(binding.etTemplateName)
            Toast.makeText(this, getString(R.string.toast_enter_tpl_name), Toast.LENGTH_SHORT).show()
            return
        }
        coordinator.saveAsNewTemplate(rawName, selectedModalTag)
        closeSaveTemplateModal()
        updateTemplateSnapshotUi()
        renderTemplateLists()
    }

    private fun selectModalTag(tag: String) {
        selectedModalTag = tag
        updateModalTagUi()
    }

    private fun updateModalTagUi() {
        val pairs = listOf(
            getString(R.string.tag_night) to binding.tagMalam,
            getString(R.string.tag_indoor) to binding.tagIndoor,
            getString(R.string.tag_outdoor) to binding.tagOutdoor,
            getString(R.string.tag_video) to binding.tagVideo,
            getString(R.string.tag_creative) to binding.tagKreatif
        )
        pairs.forEach { (label, tv) ->
            val active = label == selectedModalTag
            if (active) {
                tv.setBackgroundResource(R.drawable.bg_hw_step_btn)
                tv.setTextColor(getColor(R.color.accent_flash))
                tv.setTypeface(null, Typeface.BOLD)
            } else {
                tv.background = null
                tv.setTextColor(getColor(R.color.text_muted))
                tv.setTypeface(null, Typeface.NORMAL)
            }
        }
    }

    private fun openResetModal() {
        isResetModalOpen = true
        binding.modalConfirmReset.visibility = View.VISIBLE
        binding.modalConfirmReset.alpha = 0f
        binding.modalConfirmReset.animate().alpha(1f).setDuration(150L).start()
    }

    private fun closeResetModal() {
        isResetModalOpen = false
        binding.modalConfirmReset.visibility = View.GONE
    }

    private fun hideKeyboard() {
        val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager ?: return
        val target = currentFocus ?: binding.etTemplateName
        imm.hideSoftInputFromWindow(target.windowToken, 0)
    }

    private fun activePowerPercent(): Int {
        val s = coordinator.settings.value
        return if (s.cameraMode == CameraOperatingMode.VIDEO_FILL) {
            s.videoStrengthPercent
        } else {
            s.photoStrengthPercent
        }
    }

    private fun applyContextualPower(pct: Int) {
        if (coordinator.settings.value.cameraMode == CameraOperatingMode.VIDEO_FILL) {
            coordinator.updateSettings { it.copy(videoStrengthPercent = pct) }
        } else {
            coordinator.updateSettings { it.copy(photoStrengthPercent = pct) }
        }
        refreshAllViews()
    }

    private fun chooseFlashTile(v: View, type: FlashType) {
        hapticClick(v)
        coordinator.selectFlashType(type)
        syncControlsFromSettings()
    }

    private fun setQuickDuration(v: View, ms: Long) {
        hapticClick(v)
        coordinator.updateSettings { it.copy(blipDurationMs = ms) }
        syncControlsFromSettings()
    }

    private fun setBounceMode(v: View, mode: ScreenBounceMode) {
        hapticClick(v)
        coordinator.updateSettings { it.copy(screenBounceMode = mode) }
        refreshAllViews()
    }

    private fun setupCameraTabControls() {
        binding.btnScanBle.setOnClickListener {
            hapticClick(it)
            ensureBlePermissions {
                if (coordinator.bleClient.state.value.status == Insta360BleClient.ConnectionState.SCANNING) {
                    coordinator.bleClient.stopScan()
                } else {
                    coordinator.bleClient.startScan()
                }
            }
        }

        binding.btnDisconnectBle.setOnClickListener {
            hapticClick(it)
            coordinator.bleClient.disconnect()
        }

        binding.btnToggleGpsRemote.setOnClickListener {
            hapticClick(it)
            ensureBlePermissions {
                if (coordinator.remoteServer.state.value.isRunning) {
                    coordinator.remoteServer.stop()
                } else {
                    coordinator.bleClient.disconnect()
                    if (coordinator.remoteServer.start()) {
                        FlashAutomationService.startOrUpdate(this)
                    }
                }
            }
        }
    }

    private fun setupAdvancedControls() {
        binding.segLangEn.setOnClickListener {
            hapticClick(it)
            coordinator.setAppLanguage(AppLanguage.ENGLISH)
            (application as AceFlashApp).applySavedLocale(AppLanguage.ENGLISH)
            refreshAllViews()
        }
        binding.segLangId.setOnClickListener {
            hapticClick(it)
            coordinator.setAppLanguage(AppLanguage.INDONESIAN)
            (application as AceFlashApp).applySavedLocale(AppLanguage.INDONESIAN)
            refreshAllViews()
        }

        binding.segSyncShutterFirst.setOnClickListener {
            hapticClick(it)
            coordinator.updateSettings { s -> s.copy(syncOrder = SyncOrder.SHUTTER_FIRST) }
            refreshAllViews()
        }
        binding.segSyncFlashFirst.setOnClickListener {
            hapticClick(it)
            coordinator.updateSettings { s -> s.copy(syncOrder = SyncOrder.FLASH_FIRST) }
            refreshAllViews()
        }

        binding.vernierSyncOffset.onValueChanged = { v, fromUser ->
            if (!suppressUiCallbacks && fromUser) {
                coordinator.updateSettings { s -> s.copy(syncOffsetMs = v.toLong()) }
                refreshAllViews()
            }
        }
        binding.btnSyncMinus.setOnClickListener {
            hapticTick(it)
            val next = (coordinator.settings.value.syncOffsetMs - 10L).coerceAtLeast(0L)
            coordinator.updateSettings { s -> s.copy(syncOffsetMs = next) }
            syncControlsFromSettings()
        }
        binding.btnSyncPlus.setOnClickListener {
            hapticTick(it)
            val next = (coordinator.settings.value.syncOffsetMs + 10L).coerceAtMost(500L)
            coordinator.updateSettings { s -> s.copy(syncOffsetMs = next) }
            syncControlsFromSettings()
        }

        binding.segProtoHeader16.setOnClickListener {
            hapticClick(it)
            coordinator.setWireFormat(Insta360Protocol.WireFormat.HEADER16)
            refreshAllViews()
        }
        binding.segProtoNet.setOnClickListener {
            hapticClick(it)
            coordinator.setWireFormat(Insta360Protocol.WireFormat.NETWORK_X5)
            refreshAllViews()
        }
        binding.segProtoGo2.setOnClickListener {
            hapticClick(it)
            coordinator.setWireFormat(Insta360Protocol.WireFormat.GO2_FF)
            refreshAllViews()
        }

        binding.btnSaveAdvanced.setOnClickListener {
            hapticClick(it)
            coordinator.saveCurrentSettingsExplicitly()
        }
        binding.btnResetAdvanced.setOnClickListener {
            hapticClick(it)
            openResetModal()
        }

        binding.swStatusPolling.setOnCheckedChangeListener { v, checked ->
            if (!suppressUiCallbacks) {
                hapticClick(v)
                coordinator.updateSettings { it.copy(statusPollingEnabled = checked) }
            }
        }

        binding.swShowAllBle.setOnCheckedChangeListener { v, checked ->
            if (!suppressUiCallbacks) {
                hapticClick(v)
                coordinator.updateSettings { it.copy(showAllBleDevices = checked) }
            }
        }

        // Diagnostic 2x3 Keypad
        binding.btnCmdAuth.setOnClickListener {
            hapticTick(it)
            lifecycleScope.launch { coordinator.bleClient.sendCheckAuthorization() }
        }
        binding.btnCmdStatus.setOnClickListener {
            hapticTick(it)
            lifecycleScope.launch { coordinator.bleClient.sendGetCaptureStatus() }
        }
        binding.btnCmdPhoto.setOnClickListener {
            hapticTick(it)
            lifecycleScope.launch { coordinator.bleClient.sendTakePhoto() }
        }
        binding.btnCmdRecStart.setOnClickListener {
            hapticTick(it)
            lifecycleScope.launch { coordinator.bleClient.sendStartCapture() }
        }
        binding.btnCmdRecStop.setOnClickListener {
            hapticTick(it)
            lifecycleScope.launch { coordinator.bleClient.sendStopCapture() }
        }
        binding.btnCmdCe80Shutter.setOnClickListener {
            hapticTick(it)
            coordinator.remoteServer.sendShutter()
        }
        binding.btnClearLog.setOnClickListener {
            hapticClick(it)
            coordinator.packetLog.clear()
        }
        binding.btnCopyLog.setOnClickListener {
            hapticClick(it)
            val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            cm.setPrimaryClip(ClipData.newPlainText("AceFlash Log", coordinator.packetLog.formatAll()))
            Toast.makeText(this, getString(R.string.toast_log_copied), Toast.LENGTH_SHORT).show()
        }
    }

    private fun syncControlsFromSettings() {
        val s = coordinator.settings.value
        suppressUiCallbacks = true
        try {
            binding.vernierBlipDuration.value = s.blipDurationMs.toInt()
            binding.vernierStrobeCount.value = s.strobeCount
            binding.vernierStrobeGap.value = s.strobeGapMs.toInt()
            binding.powerMatrixBar.powerPercent = activePowerPercent()

            binding.swReactiveKeyFlash.isChecked = s.reactiveKeyFlashEnabled
            binding.swVolumeTrigger.isChecked = s.volumeTriggerEnabled
            binding.swClapTrigger.isChecked = s.clapTriggerEnabled
            binding.swIntervalTrigger.isChecked = s.intervalEnabled
            binding.vernierClapSensitivity.value = s.clapSensitivity
            binding.vernierIntervalSec.value = s.intervalSec

            binding.vernierSyncOffset.value = s.syncOffsetMs.toInt()
            binding.swStatusPolling.isChecked = s.statusPollingEnabled
            binding.swShowAllBle.isChecked = s.showAllBleDevices
        } finally {
            suppressUiCallbacks = false
        }
        refreshAllViews()
    }

    private fun refreshAllViews() {
        val s = coordinator.settings.value
        val fs = coordinator.flashController.state.value
        val isVideoOnly = s.cameraMode == CameraOperatingMode.VIDEO_FILL
        val activePower = activePowerPercent()

        // 1. Hero Mode Detent Rail
        val modeViews = listOf(binding.segModePhoto, binding.segModeVideo, binding.segModeAuto)
        val activeModeIdx = when (s.cameraMode) {
            CameraOperatingMode.PHOTO_BLIP -> 0
            CameraOperatingMode.VIDEO_FILL -> 1
            CameraOperatingMode.AUTO -> 2
        }
        modeViews.forEachIndexed { idx, tv ->
            if (idx == activeModeIdx) {
                tv.setBackgroundResource(R.drawable.bg_mode_rail_active)
                tv.setTextColor(getColor(R.color.white))
                tv.setTypeface(null, Typeface.BOLD)
            } else {
                tv.background = null
                tv.setTextColor(Color.parseColor("#99FFFFFF"))
                tv.setTypeface(null, Typeface.NORMAL)
            }
        }

        // 2. Dynamic Hero Studio Photography (cross-fade on change)
        val targetHeroRes = if (isVideoOnly) {
            R.drawable.img_fresnel_emitter
        } else {
            when (s.flashType) {
                FlashType.SNAP_BLIP -> R.drawable.img_hero_snap
                FlashType.TTL_DOUBLE -> R.drawable.img_hero_ttl
                FlashType.RED_EYE -> R.drawable.img_hero_redeye
                FlashType.STROBE_MULTI -> R.drawable.img_hero_strobe
                FlashType.SOFT_FADE -> R.drawable.img_hero_fade
                FlashType.NIGHT_HDR -> R.drawable.img_hero_night
            }
        }
        if (lastHeroResId != targetHeroRes) {
            lastHeroResId = targetHeroRes
            binding.ivHeroPhoto.alpha = 0.55f
            binding.ivHeroPhoto.setImageResource(targetHeroRes)
            binding.ivHeroPhoto.animate().alpha(1f).setDuration(240L).start()
        }

        // 3. Hero Title, Subtitle, & Shutter Spec Caption
        val isId = coordinator.isIndonesian()
        binding.tvHeroTitle.text = if (isVideoOnly) {
            getString(R.string.hero_title_video_fmt, s.videoStrengthPercent)
        } else {
            getString(R.string.hero_title_photo_fmt, s.flashType.localizedTitle(isId), s.blipDurationMs)
        }
        binding.tvHeroSubtitle.text = if (!s.reactiveKeyFlashEnabled) {
            getString(R.string.hero_subtitle_reactive_off)
        } else {
            s.cameraMode.localizedHint(isId)
        }
        binding.tvShutterSpecCaption.text = if (isVideoOnly) {
            getString(R.string.shutter_spec_video_fmt, activePower)
        } else {
            val frac = when {
                activePower >= 100 -> "1/1"
                activePower >= 80 -> "3/4"
                activePower >= 50 -> "1/2"
                activePower >= 30 -> "1/4"
                else -> "1/8"
            }
            "${s.blipDurationMs}ms · $frac"
        }

        // 4. Contextual visibility
        binding.sectionFlashStyles.visibility = if (isVideoOnly) View.GONE else View.VISIBLE
        binding.blockBlipDuration.visibility = if (isVideoOnly) View.GONE else View.VISIBLE
        binding.layoutStrobeConfig.visibility =
            if (!isVideoOnly && s.flashType == FlashType.STROBE_MULTI) View.VISIBLE else View.GONE

        // 5. Gaya Kilat 2x3 Keypad visual state + pulse badge
        binding.tvPulseCountLabel.text = when (s.flashType) {
            FlashType.SNAP_BLIP -> "1x Blip"
            FlashType.TTL_DOUBLE -> "2x Pulse"
            FlashType.RED_EYE -> "3x Pre + Main"
            FlashType.STROBE_MULTI -> "Multi-Strobe"
            FlashType.SOFT_FADE -> "Smooth Decay"
            FlashType.NIGHT_HDR -> "Long Hold"
        }
        binding.durSnap.text = if (s.flashType == FlashType.SNAP_BLIP) "${s.blipDurationMs}ms" else "240ms"
        binding.durTtl.text = if (s.flashType == FlashType.TTL_DOUBLE) "${s.blipDurationMs}ms" else "260ms"
        binding.durRedEye.text = if (s.flashType == FlashType.RED_EYE) "${s.blipDurationMs}ms" else "280ms"
        binding.durStrobe.text = if (s.flashType == FlashType.STROBE_MULTI) "${s.blipDurationMs}ms" else "120ms"
        binding.durFade.text = if (s.flashType == FlashType.SOFT_FADE) "${s.blipDurationMs}ms" else "360ms"
        binding.durNight.text = if (s.flashType == FlashType.NIGHT_HDR) "${s.blipDurationMs}ms" else "700ms"

        updatePresetTile(binding.tileFlashSnap, binding.tallySnap, binding.durSnap, binding.titleSnap, s.flashType == FlashType.SNAP_BLIP)
        updatePresetTile(binding.tileFlashTtl, binding.tallyTtl, binding.durTtl, binding.titleTtl, s.flashType == FlashType.TTL_DOUBLE)
        updatePresetTile(binding.tileFlashRedEye, binding.tallyRedEye, binding.durRedEye, binding.titleRedEye, s.flashType == FlashType.RED_EYE)
        updatePresetTile(binding.tileFlashStrobe, binding.tallyStrobe, binding.durStrobe, binding.titleStrobe, s.flashType == FlashType.STROBE_MULTI)
        updatePresetTile(binding.tileFlashSoftFade, binding.tallyFade, binding.durFade, binding.titleFade, s.flashType == FlashType.SOFT_FADE)
        updatePresetTile(binding.tileFlashNightHdr, binding.tallyNight, binding.durNight, binding.titleNight, s.flashType == FlashType.NIGHT_HDR)

        // 6. Duration Vernier Readout + Quick Detents
        binding.tvBlipNum.text = s.blipDurationMs.toString()
        binding.tvBlipHint.text = getString(
            when {
                s.blipDurationMs <= 140L -> R.string.hint_dur_fast
                s.blipDurationMs <= 300L -> R.string.hint_dur_ideal
                s.blipDurationMs <= 600L -> R.string.hint_dur_soft
                else -> R.string.hint_dur_night
            }
        )
        updateQuickStop(binding.quickDur120, binding.tvQuick120, binding.barQuick120, s.blipDurationMs == 120L)
        updateQuickStop(binding.quickDur240, binding.tvQuick240, binding.barQuick240, s.blipDurationMs == 240L)
        updateQuickStop(binding.quickDur500, binding.tvQuick500, binding.barQuick500, s.blipDurationMs == 500L)

        binding.tvStrobeCountVal.text = "${s.strobeCount} x"
        binding.tvStrobeGapVal.text = "${s.strobeGapMs} ms"

        // 7. 10-Cell Xenon Power Matrix Readout
        binding.tvLightPowerLabel.text = getString(
            if (isVideoOnly) R.string.label_video_brightness else R.string.label_flash_power
        )
        val multiLevel = fs.supportsVariableStrength
        binding.powerMatrixBar.lockedFullOnOff = !multiLevel
        binding.tvOnOffHardwareNote.visibility = if (!multiLevel && fs.available) View.VISIBLE else View.GONE
        binding.tvLightPowerVal.text = if (multiLevel) "$activePower%" else "ON/OFF"
        binding.tvLightPowerStop.text = getString(
            if (!multiLevel) {
                R.string.power_fixed_100
            } else if (isVideoOnly) {
                when {
                    activePower >= 90 -> R.string.power_vid_max
                    activePower >= 60 -> R.string.power_vid_balanced
                    activePower >= 30 -> R.string.power_vid_soft
                    else -> R.string.power_vid_subtle
                }
            } else {
                when {
                    activePower >= 100 -> R.string.power_photo_full
                    activePower >= 80 -> R.string.power_photo_strong
                    activePower >= 50 -> R.string.power_photo_balanced
                    activePower >= 30 -> R.string.power_photo_fill
                    else -> R.string.power_photo_soft
                }
            }
        )

        // 8. Softbox Swatches
        updateSwatchTile(binding.swatchBounceOff, binding.tvSwatchOff, s.screenBounceMode == ScreenBounceMode.OFF)
        updateSwatchTile(binding.swatchBounceWhite, binding.tvSwatchWhite, s.screenBounceMode == ScreenBounceMode.WHITE)
        updateSwatchTile(binding.swatchBounceWarm, binding.tvSwatchWarm, s.screenBounceMode == ScreenBounceMode.WARM)

        // 9. Triggers
        binding.tvAudioThreshold.text = getString(R.string.audio_sens_fmt, s.clapSensitivity)
        binding.tvIntervalSec.text = getString(R.string.interval_gap_fmt, s.intervalSec)
        binding.tvIntervalSub.text = if (s.intervalEnabled) {
            getString(R.string.trig_interval_sub_active_fmt, s.intervalSec)
        } else {
            getString(R.string.trig_interval_sub_idle)
        }
        binding.layoutAudioMeter.visibility = if (s.clapTriggerEnabled) View.VISIBLE else View.GONE
        binding.layoutIntervalConfig.visibility = if (s.intervalEnabled) View.VISIBLE else View.GONE

        // 10. Advanced Language & Sync Calibration
        updateHardwareRail2(
            binding.segLangEn,
            binding.segLangId,
            if (s.appLanguage == AppLanguage.ENGLISH) 0 else 1
        )
        updateHardwareRail2(
            binding.segSyncShutterFirst,
            binding.segSyncFlashFirst,
            if (s.syncOrder == SyncOrder.SHUTTER_FIRST) 0 else 1
        )
        binding.tvSyncOffsetLabel.text = getString(
            if (s.syncOrder == SyncOrder.SHUTTER_FIRST) {
                R.string.label_delay_after_shutter
            } else {
                R.string.label_prefire_before_shutter
            }
        )
        binding.tvSyncOffsetNum.text = s.syncOffsetMs.toString()
        binding.tvFlashTimeline.text = s.toFireConfig().describeTimeline()

        updateProtocolPills(s.wireFormat)
        updateTemplateSnapshotUi()
        updateHeroLiveStatus()
        updateStandbyText()
    }

    private fun updateTemplateSnapshotUi() {
        val s = coordinator.settings.value
        val isId = coordinator.isIndonesian()
        val activeId = coordinator.activeTemplateId.value
        val matched = coordinator.userTemplates.value.firstOrNull { it.id == activeId }
            ?: coordinator.builtInTemplates().firstOrNull { it.id == activeId }

        if (matched != null) {
            binding.tvTplActiveBadge.text = getString(R.string.tpl_active_named_badge_fmt, matched.conditionTag.uppercase())
            binding.tvTplActiveBadge.setTextColor(getColor(R.color.accent_flash))
            binding.viewTplActiveTally.setBackgroundResource(R.drawable.bg_tally_lit)
            binding.tvTplActiveTitle.text = matched.name
        } else {
            binding.tvTplActiveBadge.text = getString(R.string.tpl_active_custom_badge)
            binding.tvTplActiveBadge.setTextColor(getColor(R.color.text_muted))
            binding.viewTplActiveTally.setBackgroundResource(R.drawable.bg_tally_idle)
            binding.tvTplActiveTitle.text = if (s.cameraMode == CameraOperatingMode.VIDEO_FILL) {
                getString(R.string.hero_title_video_fmt, s.videoStrengthPercent)
            } else {
                getString(R.string.hero_title_photo_fmt, s.flashType.localizedTitle(isId), s.blipDurationMs)
            }
        }
        val preview = FlashTemplate.fromSettings("Active", "Custom", s).summarySpec(isId)
        binding.tvTplActiveSpec.text = getString(
            R.string.tpl_active_spec_fmt,
            preview,
            s.screenBounceMode.localizedLabel(isId)
        )
    }

    private fun renderTemplateLists() {
        val activeId = coordinator.activeTemplateId.value
        val userList = coordinator.userTemplates.value
        val builtInList = coordinator.builtInTemplates()

        binding.tvUserTplCount.text = getString(R.string.tpl_saved_count_fmt, userList.size)
        binding.tvUserTplEmpty.visibility = if (userList.isEmpty()) View.VISIBLE else View.GONE

        populateTemplateContainer(binding.listUserTemplates, userList, activeId)
        populateTemplateContainer(binding.listBuiltInTemplates, builtInList, activeId)
    }

    private fun populateTemplateContainer(
        container: LinearLayout,
        items: List<FlashTemplate>,
        activeId: String?
    ) {
        container.removeAllViews()
        val isId = coordinator.isIndonesian()
        val inflater = LayoutInflater.from(this)
        items.forEachIndexed { idx, tpl ->
            val card = ItemTemplateCardBinding.inflate(inflater, container, false)
            val isActive = tpl.id == activeId

            card.cardTemplateRoot.setBackgroundResource(
                if (isActive) R.drawable.bg_hw_key_selected else R.drawable.bg_hw_key
            )
            card.viewTemplateTally.setBackgroundResource(
                if (isActive) R.drawable.bg_tally_lit else R.drawable.bg_tally_idle
            )
            card.tvTemplateTag.text = tpl.conditionTag.uppercase()
            card.tvTemplateTag.setTextColor(
                getColor(if (isActive) R.color.accent_flash else R.color.text_muted)
            )
            card.tvTemplateState.text = getString(
                if (isActive) R.string.tpl_state_active else R.string.tpl_state_apply
            )
            card.tvTemplateState.setTextColor(
                getColor(if (isActive) R.color.accent_flash else R.color.text_secondary)
            )
            card.tvTemplateName.text = tpl.name
            card.tvTemplateName.setTextColor(
                getColor(if (isActive) R.color.accent_flash else R.color.text_primary)
            )
            card.tvTemplateSpec.text = tpl.summarySpec(isId)

            if (!tpl.isBuiltIn) {
                card.btnDeleteTemplate.visibility = View.VISIBLE
                card.btnDeleteTemplate.setOnClickListener {
                    hapticClick(it)
                    coordinator.deleteUserTemplate(tpl.id)
                }
            } else {
                card.btnDeleteTemplate.visibility = View.GONE
            }

            if (idx == items.lastIndex) {
                val lp = card.cardTemplateRoot.layoutParams as? ViewGroup.MarginLayoutParams
                lp?.bottomMargin = 0
                card.cardTemplateRoot.layoutParams = lp
            }

            card.cardTemplateRoot.setOnClickListener {
                hapticClick(it)
                coordinator.applyTemplate(tpl)
                syncControlsFromSettings()
                renderTemplateLists()
            }
            container.addView(card.root)
        }
    }

    private fun updatePresetTile(card: View, tally: View, dur: TextView, title: TextView, selected: Boolean) {
        card.setBackgroundResource(if (selected) R.drawable.bg_hw_key_selected else R.drawable.bg_hw_key)
        tally.setBackgroundResource(if (selected) R.drawable.bg_tally_lit else R.drawable.bg_tally_idle)
        dur.setTextColor(getColor(if (selected) R.color.accent_flash else R.color.text_muted))
        title.setTextColor(getColor(if (selected) R.color.accent_flash else R.color.text_primary))
    }

    private fun updateQuickStop(box: View, label: TextView, bar: View, active: Boolean) {
        if (active) {
            box.setBackgroundResource(R.drawable.bg_hw_step_btn)
            label.setTextColor(getColor(R.color.text_primary))
            label.setTypeface(Typeface.MONOSPACE, Typeface.BOLD)
            bar.visibility = View.VISIBLE
        } else {
            box.background = null
            label.setTextColor(getColor(R.color.text_muted))
            label.setTypeface(Typeface.MONOSPACE, Typeface.NORMAL)
            bar.visibility = View.GONE
        }
    }

    private fun updateSwatchTile(card: View, label: TextView, active: Boolean) {
        if (active) {
            card.setBackgroundResource(R.drawable.bg_hw_key_selected)
            label.setTextColor(getColor(R.color.accent_flash))
        } else {
            card.background = null
            label.setTextColor(getColor(R.color.text_primary))
        }
    }

    private fun updateProtocolPills(fmt: Insta360Protocol.WireFormat) {
        val views = listOf(binding.segProtoHeader16, binding.segProtoNet, binding.segProtoGo2)
        val activeIdx = when (fmt) {
            Insta360Protocol.WireFormat.HEADER16 -> 0
            Insta360Protocol.WireFormat.NETWORK_X5 -> 1
            Insta360Protocol.WireFormat.GO2_FF -> 2
        }
        views.forEachIndexed { idx, tv ->
            if (idx == activeIdx) {
                tv.setBackgroundResource(R.drawable.bg_hw_step_btn)
                tv.setTextColor(getColor(R.color.text_primary))
                tv.setTypeface(null, Typeface.BOLD)
            } else {
                tv.background = null
                tv.setTextColor(getColor(R.color.text_muted))
                tv.setTypeface(null, Typeface.NORMAL)
            }
        }
    }

    private fun updateHardwareRail2(first: TextView, second: TextView, selectedIdx: Int) {
        val views = listOf(first, second)
        views.forEachIndexed { idx, tv ->
            if (idx == selectedIdx) {
                tv.setBackgroundResource(R.drawable.bg_hw_step_btn)
                tv.setTextColor(getColor(R.color.text_primary))
                tv.setTypeface(null, Typeface.BOLD)
            } else {
                tv.background = null
                tv.setTextColor(getColor(R.color.text_muted))
                tv.setTypeface(null, Typeface.NORMAL)
            }
        }
    }

    private fun observeState() {
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch {
                    coordinator.bleClient.state.collect { updateConnectionUi() }
                }
                launch {
                    coordinator.remoteServer.state.collect { updateConnectionUi() }
                }
                launch {
                    coordinator.manualTorchOn.collect { manualOn ->
                        binding.viewTorchTally.setBackgroundResource(
                            if (manualOn) R.drawable.bg_tally_lit else R.drawable.bg_tally_idle
                        )
                        binding.btnTorchOverride.setBackgroundResource(
                            if (manualOn) R.drawable.bg_hw_key_selected else R.drawable.bg_hw_key
                        )
                        binding.ivTorchIcon.imageTintList = ColorStateList.valueOf(
                            getColor(if (manualOn) R.color.accent_flash else R.color.text_secondary)
                        )
                    }
                }
                launch {
                    coordinator.flashController.state.collect { fs ->
                        // Fresnel emitter optical ring + Hero Xenon bloom
                        if (fs.isOn) {
                            binding.viewFresnelRing.setBackgroundResource(R.drawable.bg_fresnel_ring_lit)
                            binding.boxFresnelOrb.animate().scaleX(1.06f).scaleY(1.06f).setDuration(80L).start()
                            val bloomAlpha = (0.35f + (fs.currentPercent / 100f) * 0.45f).coerceIn(0.35f, 0.85f)
                            binding.viewHeroBloom.animate().alpha(bloomAlpha).setDuration(60L).start()
                        } else {
                            binding.viewFresnelRing.setBackgroundResource(R.drawable.bg_fresnel_ring_idle)
                            binding.boxFresnelOrb.animate().scaleX(1f).scaleY(1f).setDuration(140L).start()
                            binding.viewHeroBloom.animate().alpha(0f).setDuration(140L).start()
                        }

                        // Sync AMOLED/IPS Screen Softbox Bounce Overlay
                        when (fs.screenBounceActive) {
                            ScreenBounceMode.WHITE -> {
                                applyWindowBrightness(ScreenBounceMode.WHITE)
                                binding.viewScreenFlashOverlay.setBackgroundColor(Color.WHITE)
                                binding.viewScreenFlashOverlay.visibility = View.VISIBLE
                            }
                            ScreenBounceMode.WARM -> {
                                applyWindowBrightness(ScreenBounceMode.WARM)
                                binding.viewScreenFlashOverlay.setBackgroundColor(Color.parseColor("#FFE0A8"))
                                binding.viewScreenFlashOverlay.visibility = View.VISIBLE
                            }
                            ScreenBounceMode.OFF -> {
                                binding.viewScreenFlashOverlay.visibility = View.GONE
                                applyWindowBrightness(ScreenBounceMode.OFF)
                            }
                        }

                        binding.tvTorchCapability.text = when {
                            !fs.available -> getString(R.string.hw_flash_unavailable)
                            fs.supportsVariableStrength ->
                                getString(R.string.hw_flash_multilevel_fmt, fs.maxStrengthLevel)
                            else ->
                                getString(R.string.hw_flash_standard)
                        }

                        refreshAllViews()
                    }
                }
                launch {
                    coordinator.bleClient.scannedDevices.collect { devices ->
                        renderDeviceList(devices)
                    }
                }
                launch {
                    coordinator.clapTrigger.liveLevelPercent.collect { lvl ->
                        binding.pbAudioLevel.progress = lvl
                        binding.tvAudioLiveDb.text = getString(R.string.audio_level_fmt, lvl)
                    }
                }
                launch {
                    coordinator.packetLog.logs.collect { list ->
                        binding.tvLogSummary.text = getString(R.string.log_count_fmt, list.size)
                        binding.tvBleLog.text = coordinator.packetLog.formatAll()
                        binding.scrollBleLog.post {
                            binding.scrollBleLog.fullScroll(View.FOCUS_DOWN)
                        }
                    }
                }
                launch {
                    coordinator.userTemplates.collect {
                        renderTemplateLists()
                        updateTemplateSnapshotUi()
                    }
                }
                launch {
                    coordinator.activeTemplateId.collect {
                        renderTemplateLists()
                        updateTemplateSnapshotUi()
                    }
                }
                launch {
                    coordinator.toastMessages.collect { msg ->
                        Toast.makeText(this@MainActivity, msg, Toast.LENGTH_LONG).show()
                    }
                }
            }
        }
    }

    private fun updateConnectionUi() {
        val ble = coordinator.bleClient.state.value
        val rem = coordinator.remoteServer.state.value

        val isScanning = ble.status == Insta360BleClient.ConnectionState.SCANNING
        val isConnecting = ble.status == Insta360BleClient.ConnectionState.CONNECTING
        val isDirectConnected = ble.status == Insta360BleClient.ConnectionState.CONNECTED
        val isRemoteConnected = rem.connectedCameraAddress != null

        // Scan / Disconnect Buttons in Kamera Tab
        binding.btnScanBle.text = getString(if (isScanning) R.string.btn_stop_scan else R.string.btn_scan)
        if (isScanning) {
            binding.btnScanBle.setBackgroundResource(R.drawable.bg_hw_key_selected)
            binding.btnScanBle.setTextColor(getColor(R.color.accent_flash))
        } else {
            binding.btnScanBle.setBackgroundResource(R.drawable.bg_hw_ble)
            binding.btnScanBle.setTextColor(getColor(R.color.on_ble))
        }
        binding.btnDisconnectBle.visibility = if (isDirectConnected) View.VISIBLE else View.GONE

        // Machined BLE Optical Sync Beacon visual state
        val isAnyConnected = isDirectConnected || isRemoteConnected
        binding.boxCamBeaconRing.setBackgroundResource(
            if (isAnyConnected) R.drawable.bg_cam_badge_mint else R.drawable.bg_cam_badge_neutral
        )
        binding.ivCamBeaconIcon.imageTintList = ColorStateList.valueOf(
            getColor(
                when {
                    isAnyConnected -> R.color.accent_ble
                    isScanning || isConnecting -> R.color.accent_flash
                    else -> R.color.text_secondary
                }
            )
        )
        binding.tvCamHeroProto.text = getString(
            if (isRemoteConnected || rem.isRunning) R.string.cam_proto_remote else R.string.cam_proto_direct
        )
        binding.tvCamHeroProto.setTextColor(
            getColor(
                when {
                    isAnyConnected -> R.color.accent_ble_bright
                    isScanning || isConnecting -> R.color.accent_flash
                    else -> R.color.text_muted
                }
            )
        )

        // Camera Hero Text
        val battStr = ble.batteryPercent?.let { getString(R.string.cam_hero_batt_fmt, it) } ?: ""
        when {
            isDirectConnected -> {
                binding.tvCamHeroTitle.text = ble.deviceName ?: "Insta360 Ace Pro 2"
                binding.tvCamHeroDesc.text = getString(R.string.cam_hero_connected_desc_fmt, battStr)
            }
            isRemoteConnected -> {
                binding.tvCamHeroTitle.text = getString(R.string.header_remote_connected)
                binding.tvCamHeroDesc.text = getString(R.string.cam_hero_remote_desc)
            }
            isScanning -> {
                binding.tvCamHeroTitle.text = getString(R.string.cam_hero_scanning_title)
                binding.tvCamHeroDesc.text = getString(R.string.cam_hero_scanning_desc)
            }
            isConnecting -> {
                binding.tvCamHeroTitle.text = getString(R.string.cam_hero_connecting_title)
                binding.tvCamHeroDesc.text = getString(R.string.cam_hero_connecting_desc)
            }
            else -> {
                binding.tvCamHeroTitle.text = getString(R.string.cam_hero_idle_title)
                binding.tvCamHeroDesc.text = getString(R.string.cam_hero_idle_desc)
            }
        }

        // GPS Remote Card
        binding.tvToggleGpsRemote.text = getString(if (rem.isRunning) R.string.btn_stop_remote else R.string.btn_start_remote)
        binding.btnToggleGpsRemote.setBackgroundResource(if (rem.isRunning) R.drawable.bg_hw_danger else R.drawable.bg_hw_key)
        binding.tvToggleGpsRemote.setTextColor(getColor(if (rem.isRunning) R.color.accent_rec else R.color.text_primary))
        binding.viewRemoteDot.backgroundTintList = ColorStateList.valueOf(
            getColor(if (rem.isRunning) R.color.accent_ble else R.color.text_muted)
        )
        binding.tvRemoteServerInfo.text = when {
            rem.lastError != null -> getString(R.string.remote_error_fmt, rem.lastError)
            isRemoteConnected -> getString(R.string.remote_connected)
            rem.isAdvertising -> getString(R.string.remote_advertising)
            rem.isRunning -> getString(R.string.remote_starting)
            else -> getString(R.string.remote_inactive)
        }

        // Floating Header Subtitle
        val shortBatt = ble.batteryPercent?.let { " · $it%" } ?: ""
        when {
            isDirectConnected -> {
                binding.tvConnectionStatus.text = getString(
                    R.string.header_connected_fmt,
                    ble.deviceName ?: "Ace Pro 2",
                    shortBatt
                )
                binding.tvConnectionStatus.setTextColor(getColor(R.color.accent_ble_bright))
            }
            isRemoteConnected -> {
                binding.tvConnectionStatus.text = getString(R.string.header_remote_connected)
                binding.tvConnectionStatus.setTextColor(getColor(R.color.accent_ble_bright))
            }
            isConnecting -> {
                binding.tvConnectionStatus.text = getString(R.string.header_connecting)
                binding.tvConnectionStatus.setTextColor(getColor(R.color.accent_flash_bright))
            }
            isScanning -> {
                binding.tvConnectionStatus.text = getString(R.string.header_scanning)
                binding.tvConnectionStatus.setTextColor(getColor(R.color.accent_flash_bright))
            }
            rem.isRunning -> {
                binding.tvConnectionStatus.text = getString(R.string.header_remote_ready)
                binding.tvConnectionStatus.setTextColor(getColor(R.color.accent_flash_bright))
            }
            else -> {
                binding.tvConnectionStatus.text = getString(R.string.header_not_connected)
                binding.tvConnectionStatus.setTextColor(Color.parseColor("#BFFFFFFF"))
            }
        }

        updateHeroLiveStatus()
        updateStandbyText()
        renderDeviceList(coordinator.bleClient.scannedDevices.value)
    }

    private fun updateHeroLiveStatus() {
        val ble = coordinator.bleClient.state.value
        val fs = coordinator.flashController.state.value
        val isConnected = ble.status == Insta360BleClient.ConnectionState.CONNECTED ||
            coordinator.remoteServer.state.value.connectedCameraAddress != null
        val pct = activePowerPercent()

        when {
            fs.isOn -> {
                binding.tvHeroStatusLine.text = getString(R.string.hero_status_firing_fmt, fs.currentPercent, pct)
                binding.tvHeroStatusLine.setTextColor(getColor(R.color.accent_flash_bright))
                binding.viewHeroStatusDot.backgroundTintList = ColorStateList.valueOf(getColor(R.color.accent_flash))
            }
            ble.captureKind == Insta360Protocol.CaptureKind.VIDEO_RECORDING -> {
                val mm = ble.elapsedSec / 60
                val ss = ble.elapsedSec % 60
                binding.tvHeroStatusLine.text = getString(R.string.hero_status_rec_fmt, mm, ss, pct)
                binding.tvHeroStatusLine.setTextColor(Color.parseColor("#FF6B6B"))
                binding.viewHeroStatusDot.backgroundTintList = ColorStateList.valueOf(getColor(R.color.accent_rec))
            }
            ble.captureKind == Insta360Protocol.CaptureKind.PHOTO_ACTIVE ||
                ble.captureKind == Insta360Protocol.CaptureKind.SELF_TIMER -> {
                binding.tvHeroStatusLine.text = getString(R.string.hero_status_shooting_fmt, pct)
                binding.tvHeroStatusLine.setTextColor(getColor(R.color.accent_flash_bright))
                binding.viewHeroStatusDot.backgroundTintList = ColorStateList.valueOf(getColor(R.color.accent_flash))
            }
            isConnected -> {
                binding.tvHeroStatusLine.text = getString(R.string.hero_status_ready_fmt, pct)
                binding.tvHeroStatusLine.setTextColor(getColor(R.color.accent_ble_bright))
                binding.viewHeroStatusDot.backgroundTintList = ColorStateList.valueOf(getColor(R.color.accent_ble))
            }
            else -> {
                binding.tvHeroStatusLine.text = getString(R.string.hero_status_offline_fmt, pct)
                binding.tvHeroStatusLine.setTextColor(Color.parseColor("#99FFFFFF"))
                binding.viewHeroStatusDot.backgroundTintList = ColorStateList.valueOf(Color.parseColor("#73FFFFFF"))
            }
        }
    }

    private fun updateStandbyText() {
        val s = coordinator.settings.value
        val isId = coordinator.isIndonesian()
        val ble = coordinator.bleClient.state.value
        val fs = coordinator.flashController.state.value
        binding.tvStandbyMode.text = if (s.cameraMode == CameraOperatingMode.VIDEO_FILL) {
            getString(R.string.hero_title_video_fmt, s.videoStrengthPercent)
        } else {
            getString(R.string.hero_title_photo_fmt, s.flashType.localizedTitle(isId), s.blipDurationMs)
        }
        val connected = ble.status == Insta360BleClient.ConnectionState.CONNECTED ||
            coordinator.remoteServer.state.value.connectedCameraAddress != null
        binding.tvStandbyCamera.text = if (connected) {
            getString(R.string.standby_ready_fmt, ble.deviceName ?: "Ace Pro 2")
        } else {
            getString(R.string.standby_not_connected)
        }
        val dotColor = when {
            fs.isOn -> getColor(R.color.accent_flash)
            connected -> getColor(R.color.accent_ble)
            else -> Color.parseColor("#4B5262")
        }
        binding.viewStandbyDot.backgroundTintList = ColorStateList.valueOf(dotColor)
    }

    private fun renderDeviceList(devices: List<ScannedCamera>) {
        val container = binding.listBleDevices
        container.removeAllViews()
        binding.tvScanEmpty.visibility = if (devices.isEmpty()) View.VISIBLE else View.GONE
        binding.tvScanCount.text = if (devices.isEmpty()) "" else getString(R.string.scan_count_fmt, devices.size)

        val ble = coordinator.bleClient.state.value
        val isDirectConnected = ble.status == Insta360BleClient.ConnectionState.CONNECTED
        val inflater = LayoutInflater.from(this)

        devices.forEachIndexed { idx, cam ->
            val row = ItemBleDeviceBinding.inflate(inflater, container, false)
            row.tvDeviceName.text = cam.name
            val signalText = getString(
                when {
                    cam.rssi >= -60 -> R.string.signal_very_strong
                    cam.rssi >= -75 -> R.string.signal_strong
                    cam.rssi >= -88 -> R.string.signal_fair
                    else -> R.string.signal_weak
                }
            )
            val bars = when {
                cam.rssi >= -60 -> 4
                cam.rssi >= -75 -> 3
                cam.rssi >= -88 -> 2
                else -> 1
            }
            row.viewSignalBars.barsCount = bars
            row.viewSignalBars.highlightMint = cam.isInsta360Hint
            row.tvDeviceMeta.text = if (cam.isInsta360Hint) "Insta360 · $signalText" else signalText

            row.boxDeviceIcon.setBackgroundResource(
                if (cam.isInsta360Hint) R.drawable.bg_cam_badge_mint else R.drawable.bg_cam_badge_neutral
            )
            row.ivDeviceIcon.imageTintList = ColorStateList.valueOf(
                getColor(if (cam.isInsta360Hint) R.color.accent_ble else R.color.text_secondary)
            )

            val isThisConnected = isDirectConnected && ble.deviceAddress == cam.address
            if (isThisConnected) {
                row.tvDeviceTag.text = getString(R.string.device_connected)
                row.tvDeviceTag.background = null
                row.tvDeviceTag.setTextColor(getColor(R.color.accent_ble))
            } else {
                row.tvDeviceTag.text = getString(R.string.device_connect)
                row.tvDeviceTag.setBackgroundResource(R.drawable.bg_hw_key)
                row.tvDeviceTag.setTextColor(getColor(R.color.text_primary))
            }

            row.root.setOnClickListener {
                hapticClick(it)
                ensureBlePermissions {
                    coordinator.remoteServer.stop()
                    coordinator.bleClient.connect(cam)
                    FlashAutomationService.startOrUpdate(this)
                    selectBottomTab(0)
                }
            }
            container.addView(row.root)

            if (idx < devices.size - 1) {
                val divider = View(this).apply {
                    layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(1))
                    setBackgroundColor(getColor(R.color.stroke_hairline))
                }
                container.addView(divider)
            }
        }
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        if (coordinator.settings.value.volumeTriggerEnabled) {
            when (keyCode) {
                KeyEvent.KEYCODE_VOLUME_UP,
                KeyEvent.KEYCODE_VOLUME_DOWN,
                KeyEvent.KEYCODE_CAMERA -> {
                    if (event?.repeatCount == 0) {
                        coordinator.triggerAutoPhotoFlashSync("HardwareKey")
                    }
                    return true
                }
            }
        }
        return super.onKeyDown(keyCode, event)
    }

    private fun ensureBlePermissions(onGranted: () -> Unit) {
        val needed = mutableListOf<String>()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            needed.add(Manifest.permission.BLUETOOTH_SCAN)
            needed.add(Manifest.permission.BLUETOOTH_CONNECT)
            needed.add(Manifest.permission.BLUETOOTH_ADVERTISE)
        } else {
            needed.add(Manifest.permission.ACCESS_FINE_LOCATION)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            needed.add(Manifest.permission.POST_NOTIFICATIONS)
        }

        val missing = needed.filter {
            ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED
        }
        if (missing.isEmpty()) {
            onGranted()
        } else {
            pendingActionAfterBlePerm = onGranted
            blePermissionLauncher.launch(missing.toTypedArray())
        }
    }

    private fun hapticClick(v: View) {
        v.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK)
    }

    private fun hapticTick(v: View) {
        v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()
}
