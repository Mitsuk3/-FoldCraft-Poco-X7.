package com.tungsten.fcl.control.view

import android.annotation.SuppressLint
import android.content.Context
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View
import androidx.lifecycle.lifecycleScope
import com.mio.datastore.GameItemBarSetting
import com.mio.datastore.appSettingsDataStore
import com.tungsten.fcl.control.GameItemBarSettingDialog
import com.tungsten.fcl.control.GameMenu
import com.tungsten.fcl.R
import org.lwjgl.glfw.CallbackBridge
import android.os.SystemClock
import com.tungsten.fcl.setting.GameOption
import com.tungsten.fcl.setting.GameOption.GameOptionListener
import com.tungsten.fclauncher.keycodes.FCLKeycodes
import com.tungsten.fclauncher.keycodes.MinecraftKeyBindingMapper
import kotlinx.coroutines.launch

class GameItemBar @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {
    private lateinit var gameMenu: GameMenu
    private lateinit var gameOption: GameOption
    var optionListener: GameOptionListener? = null
        private set
    private var restore: Runnable? = null
    private var activePointer = -1
    private var lastMovePosition = 0
    private val geometryTask = Runnable { updateGeometry() }
    private val textureLocation = IntArray(2)
    private val parentLocation = IntArray(2)
    private var lastClickTime = 0L
    private var lastClickPosition = 0
    private var isTwoFingerGestureActive = false
    private var twoFingerStartY = 0f
    private val swipeDistanceThreshold = 200f

    private var setting: GameItemBarSetting? = null

    init {
        isClickable = true
        isFocusable = true
    }

    fun setup(gameMenu: GameMenu, gameOption: GameOption) {
        this.gameMenu = gameMenu
        this.gameOption = gameOption
        val texture = gameMenu.activity.findViewById<View>(R.id.texture_view)
        texture?.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
            refreshGeometry()
        }
        optionListener = GameOptionListener { manually: Boolean ->
            refreshGeometry()
            if (manually) {
                restore?.let {
                    removeCallbacks(it)
                }
                setBackgroundColor(-0x7f010000)
                restore = Runnable {
                    setBackgroundColor(0x00000000)
                    restore = null
                }
                postDelayed(restore, 1500)
            }
        }
        optionListener!!.onOptionChanged(false)
        gameOption.addGameOptionListener(optionListener)
        gameMenu.activity.lifecycleScope.launch {
            context.appSettingsDataStore.data.collect {
                setting = it.gameItemBar
            }
        }
    }

    /** Reproject the game's scaled GUI into physical touch coordinates. */
    fun refreshGeometry() {
        removeCallbacks(geometryTask)
        post(geometryTask)
    }

    private fun updateGeometry() {
        if (!::gameMenu.isInitialized || !::gameOption.isInitialized) return
        val texture = gameMenu.activity.findViewById<View>(R.id.texture_view) ?: return
        val container = parent as? View ?: return
        val bw = CallbackBridge.windowWidth
        val bh = CallbackBridge.windowHeight
        if (bw <= 0 || bh <= 0 || texture.width <= 0 || texture.height <= 0 ||
            container.width <= 0 || container.height <= 0) return
        val scale = gameOption.getGuiScale(bw, bh, 0).coerceAtLeast(1)
        val naturalWidth = HotbarGeometry.project(180, scale, bw, texture.width)
        val naturalHeight = HotbarGeometry.project(22, scale, bh, texture.height)
        val targetWidth = gameMenu.menuSetting.itemBarWidth.takeIf { it > 0 } ?: naturalWidth
        val targetHeight = gameMenu.menuSetting.itemBarHeight.takeIf { it > 0 } ?: naturalHeight
        val params = layoutParams
        if (params.width != targetWidth || params.height != targetHeight) {
            params.width = targetWidth
            params.height = targetHeight
            layoutParams = params
        }
        texture.getLocationOnScreen(textureLocation)
        container.getLocationOnScreen(parentLocation)
        translationX = (textureLocation[0] - parentLocation[0] +
                (texture.width - container.width) / 2f)
        translationY = (textureLocation[1] - parentLocation[1] +
                texture.height - container.height).toFloat()
    }

    fun notifySize(width: Int, height: Int) {
        post {
            val params = layoutParams
            params.width = width
            params.height = height
            setLayoutParams(params)
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (!::gameMenu.isInitialized || !::gameOption.isInitialized) return false
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                activePointer = event.getPointerId(event.actionIndex)
                lastMovePosition = 0
                isTwoFingerGestureActive = false
                slotAt(event, event.actionIndex)?.let { slot ->
                    sendHotbarKey(slot)
                    lastMovePosition = slot
                    val now = SystemClock.uptimeMillis()
                    if (now - lastClickTime < 200 && slot == lastClickPosition) {
                        if (setting?.doubleTapSwapHands == true) swapHands()
                        lastClickTime = 0
                        lastClickPosition = 0
                    } else {
                        lastClickTime = now
                        lastClickPosition = slot
                    }
                }
            }
            MotionEvent.ACTION_POINTER_DOWN -> {
                val index = event.findPointerIndex(activePointer)
                if (event.pointerCount == 2 && index >= 0) {
                    isTwoFingerGestureActive = true
                    twoFingerStartY = event.getY(index)
                }
            }
            MotionEvent.ACTION_MOVE -> {
                val index = event.findPointerIndex(activePointer)
                if (index >= 0) {
                    if (event.pointerCount == 1 && !isTwoFingerGestureActive &&
                        setting?.slideSelection == true) {
                        slotAt(event, index)?.let { slot ->
                            if (lastMovePosition != slot) {
                                sendHotbarKey(slot)
                                lastMovePosition = slot
                            }
                        }
                    } else if (event.pointerCount >= 2 && isTwoFingerGestureActive &&
                        twoFingerStartY - event.getY(index) > swipeDistanceThreshold) {
                        showSettingDialog()
                        isTwoFingerGestureActive = false
                        activePointer = -1
                    }
                }
            }
            MotionEvent.ACTION_POINTER_UP -> {
                if (event.getPointerId(event.actionIndex) == activePointer) activePointer = -1
                if (event.pointerCount <= 2) isTwoFingerGestureActive = false
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                activePointer = -1
                lastMovePosition = 0
                isTwoFingerGestureActive = false
            }
        }
        return true
    }

    private fun showSettingDialog() {
        if (!::gameMenu.isInitialized) return
        setting?.let {
            GameItemBarSettingDialog(context, setting!!) { result ->
                gameMenu.activity.lifecycleScope.launch {
                    context.appSettingsDataStore.updateData {
                        it.copy(gameItemBar = it.gameItemBar.copy(
                            slideSelection = result.slideSelection,
                            doubleTapSwapHands = result.doubleTapSwapHands
                        ))
                    }
                }
            }.show()
        }
    }

    private fun slotAt(e: MotionEvent, index: Int): Int? {
        val slot = HotbarGeometry.slot(e.getX(index), e.getY(index), width, height)
        return slot.takeIf { it != 0 }
    }

    fun runIfInPosition(e: MotionEvent, func: (position: Int) -> Unit) {
        slotAt(e, e.actionIndex)?.let(func)
    }

    private fun swapHands() {
        gameMenu.input.sendBoundKeyEvent(
            gameOption,
            MinecraftKeyBindingMapper.BINDING_SWAP_HANDS,
            FCLKeycodes.KEY_F,
            true
        )
        gameMenu.input.sendBoundKeyEvent(
            gameOption,
            MinecraftKeyBindingMapper.BINDING_SWAP_HANDS,
            FCLKeycodes.KEY_F,
            false
        )
    }

    private fun sendHotbarKey(position: Int) {
        val bindings = arrayOf(
            MinecraftKeyBindingMapper.BINDING_HOTBAR_1 to FCLKeycodes.KEY_1,
            MinecraftKeyBindingMapper.BINDING_HOTBAR_2 to FCLKeycodes.KEY_2,
            MinecraftKeyBindingMapper.BINDING_HOTBAR_3 to FCLKeycodes.KEY_3,
            MinecraftKeyBindingMapper.BINDING_HOTBAR_4 to FCLKeycodes.KEY_4,
            MinecraftKeyBindingMapper.BINDING_HOTBAR_5 to FCLKeycodes.KEY_5,
            MinecraftKeyBindingMapper.BINDING_HOTBAR_6 to FCLKeycodes.KEY_6,
            MinecraftKeyBindingMapper.BINDING_HOTBAR_7 to FCLKeycodes.KEY_7,
            MinecraftKeyBindingMapper.BINDING_HOTBAR_8 to FCLKeycodes.KEY_8,
            MinecraftKeyBindingMapper.BINDING_HOTBAR_9 to FCLKeycodes.KEY_9
        )

        val (binding, keycode) = bindings[position - 1]
        gameMenu.input.sendBoundKeyEvent(gameOption, binding, keycode, true)
        gameMenu.input.sendBoundKeyEvent(gameOption, binding, keycode, false)
    }

    fun dropItem() {
        gameMenu.input.sendBoundKeyEvent(
            gameOption,
            MinecraftKeyBindingMapper.BINDING_DROP,
            FCLKeycodes.KEY_Q,
            true
        )
        gameMenu.input.sendBoundKeyEvent(
            gameOption,
            MinecraftKeyBindingMapper.BINDING_DROP,
            FCLKeycodes.KEY_Q,
            false
        )
    }
}
