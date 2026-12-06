package com.pedro.miniplatformadventure

import android.app.Activity
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.media.AudioManager
import android.media.ToneGenerator
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.view.MotionEvent
import android.view.SurfaceHolder
import android.view.SurfaceView
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

class GameView(
    context: Context,
    private val startPhase: Int,
    private val tiltEnabled: Boolean,
    private val soundEnabled: Boolean
) : SurfaceView(context), Runnable {

    // Game loop
    private var gameThread: Thread? = null
    @Volatile
    private var running = false
    private val targetFps = 60
    private val frameTimeMs = 1000L / targetFps

    // World
    private val worldHeight = 720f
    private var worldWidth = 3200f
    private var screenW = 0f
    private var screenH = 0f
    private var scale = 1f
    private var cameraX = 0f

    // Player
    private val player = Player()
    private val gravity = 1800f
    private val moveSpeed = 420f
    private val jumpSpeed = -860f
    private var lives = 3
    private var score = 0
    private var currentPhase = startPhase.coerceIn(1, 3)
    private var levelComplete = false
    private var gameOver = false
    private var gameWon = false
    private var statusMessage = ""
    private var statusTimer = 0f

    // Input
    @Volatile private var moveLeft = false
    @Volatile private var moveRight = false
    @Volatile private var jumpPressed = false
    @Volatile private var tiltValue = 0f

    // Touch controls
    private val btnLeft = RectF()
    private val btnRight = RectF()
    private val btnJump = RectF()
    private val btnAction = RectF()
    private val pointerButtons = mutableMapOf<Int, String>()

    // Level objects
    private val platforms = mutableListOf<Platform>()
    private val coins = mutableListOf<Coin>()
    private val enemies = mutableListOf<Enemy>()
    private var goal = Goal(0f, 0f)

    // Paints
    private val paintSky = Paint()
    private val paintGround = Paint()
    private val paintGrass = Paint()
    private val paintPlatform = Paint()
    private val paintPlayer = Paint()
    private val paintPlayerEye = Paint()
    private val paintCoin = Paint()
    private val paintEnemy = Paint()
    private val paintEnemyEye = Paint()
    private val paintGoalPole = Paint()
    private val paintGoalFlag = Paint()
    private val paintHudText = Paint(Paint.ANTI_ALIAS_FLAG)
    private val paintHudSmall = Paint(Paint.ANTI_ALIAS_FLAG)
    private val paintButton = Paint(Paint.ANTI_ALIAS_FLAG)
    private val paintButtonText = Paint(Paint.ANTI_ALIAS_FLAG)
    private val paintOverlay = Paint()
    private val paintCenterText = Paint(Paint.ANTI_ALIAS_FLAG)
    private val paintCenterSmall = Paint(Paint.ANTI_ALIAS_FLAG)

    // Audio / vibration
    private var toneGenerator: ToneGenerator? = null

    init {
        holder.addCallback(object : SurfaceHolder.Callback {
            override fun surfaceCreated(holder: SurfaceHolder) {
                // no-op
            }

            override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) {
                screenW = width.toFloat()
                screenH = height.toFloat()
                scale = screenH / worldHeight
                layoutButtons()
            }

            override fun surfaceDestroyed(holder: SurfaceHolder) {
                // no-op
            }
        })

        paintSky.color = Color.parseColor("#87CEEB")
        paintGround.color = Color.parseColor("#8D6E63")
        paintGrass.color = Color.parseColor("#66BB6A")
        paintPlatform.color = Color.parseColor("#795548")
        paintPlayer.color = Color.parseColor("#1E88E5")
        paintPlayerEye.color = Color.WHITE
        paintCoin.color = Color.parseColor("#FFD54F")
        paintEnemy.color = Color.parseColor("#E53935")
        paintEnemyEye.color = Color.WHITE
        paintGoalPole.color = Color.parseColor("#EEEEEE")
        paintGoalFlag.color = Color.parseColor("#43A047")
        paintHudText.color = Color.WHITE
        paintHudText.textSize = 42f
        paintHudText.typeface = Typeface.DEFAULT_BOLD
        paintHudSmall.color = Color.WHITE
        paintHudSmall.textSize = 30f
        paintButton.color = Color.argb(90, 255, 255, 255)
        paintButtonText.color = Color.WHITE
        paintButtonText.textSize = 48f
        paintButtonText.textAlign = Paint.Align.CENTER
        paintButtonText.typeface = Typeface.DEFAULT_BOLD
        paintOverlay.color = Color.argb(150, 0, 0, 0)
        paintCenterText.color = Color.WHITE
        paintCenterText.textSize = 72f
        paintCenterText.textAlign = Paint.Align.CENTER
        paintCenterText.typeface = Typeface.DEFAULT_BOLD
        paintCenterSmall.color = Color.WHITE
        paintCenterSmall.textSize = 36f
        paintCenterSmall.textAlign = Paint.Align.CENTER

        if (soundEnabled) {
            try {
                toneGenerator = ToneGenerator(AudioManager.STREAM_MUSIC, 80)
            } catch (_: Throwable) {
                toneGenerator = null
            }
        }

        loadLevel(currentPhase)
        setStatus("Fase $currentPhase - Toque para jogar")
    }

    private fun layoutButtons() {
        val btnW = screenW * 0.12f
        val btnH = screenH * 0.18f
        val margin = screenW * 0.03f
        val bottom = screenH - margin

        btnLeft.set(margin, bottom - btnH, margin + btnW, bottom)
        btnRight.set(margin + btnW + margin * 0.5f, bottom - btnH, margin + btnW * 2 + margin * 0.5f, bottom)
        btnJump.set(screenW - margin - btnW, bottom - btnH, screenW - margin, bottom)
        // Exit button (top-right)
        btnAction.set(screenW - 170f, 20f, screenW - 20f, 90f)
    }

    fun resume() {
        if (running) return
        running = true
        gameThread = Thread(this)
        gameThread?.start()
    }

    fun pause() {
        running = false
        try {
            gameThread?.join(500)
        } catch (_: InterruptedException) {
            // ignore
        }
        gameThread = null
    }

    fun setTiltInput(value: Float) {
        // value[1] in landscape: positive tilts one way, negative the other.
        tiltValue = value
    }

    override fun run() {
        var lastTime = System.nanoTime()
        while (running) {
            val now = System.nanoTime()
            val deltaMs = ((now - lastTime) / 1_000_000L).coerceAtMost(50L)
            lastTime = now
            val deltaSec = deltaMs / 1000f

            if (holder.surface.isValid) {
                update(deltaSec)
                val canvas = holder.lockCanvas()
                if (canvas != null) {
                    try {
                        drawGame(canvas)
                    } finally {
                        holder.unlockCanvasAndPost(canvas)
                    }
                }
            }

            val sleep = frameTimeMs - ((System.nanoTime() - now) / 1_000_000L)
            if (sleep > 0) {
                try {
                    Thread.sleep(sleep)
                } catch (_: InterruptedException) {
                    // ignore
                }
            }
        }
    }

    private fun update(dt: Float) {
        if (statusTimer > 0f) {
            statusTimer -= dt
            if (statusTimer < 0f) statusTimer = 0f
        }

        if (gameOver || gameWon) {
            // Wait for action button (jump/action) to restart/next.
            if (jumpPressed) {
                jumpPressed = false
                handleEndAction()
            }
            return
        }

        if (levelComplete) {
            if (jumpPressed) {
                jumpPressed = false
                advancePhase()
            }
            return
        }

        var horizontal = 0f
        if (moveLeft) horizontal -= 1f
        if (moveRight) horizontal += 1f

        if (tiltEnabled) {
            // Tilt control: threshold to avoid drift.
            if (tiltValue > 1.5f) horizontal += 1f
            if (tiltValue < -1.5f) horizontal -= 1f
        }
        horizontal = horizontal.coerceIn(-1f, 1f)

        player.vx = horizontal * moveSpeed

        if (jumpPressed && player.onGround) {
            player.vy = jumpSpeed
            player.onGround = false
            playTone(ToneGenerator.TONE_PROP_BEEP, 80)
        }
        // jumpPressed is a trigger for jump; keep it false after processing.
        jumpPressed = false

        // Apply physics
        player.vy += gravity * dt
        player.x += player.vx * dt
        resolveHorizontalCollisions()

        player.y += player.vy * dt
        player.onGround = false
        resolveVerticalCollisions()

        // World bounds
        if (player.x < 0f) player.x = 0f
        if (player.x + player.w > worldWidth) player.x = worldWidth - player.w

        // Fell into hole
        if (player.y > worldHeight + 200f) {
            loseLife("Voce caiu!")
            return
        }

        // Coins
        for (coin in coins) {
            if (!coin.collected && rectsOverlap(player.rect(), coin.rect())) {
                coin.collected = true
                score += 10
                playTone(ToneGenerator.TONE_PROP_ACK, 80)
            }
        }

        // Enemies
        for (enemy in enemies) {
            if (!enemy.alive) continue
            enemy.x += enemy.vx * dt
            if (enemy.x < enemy.minX) {
                enemy.x = enemy.minX
                enemy.vx = abs(enemy.vx)
            } else if (enemy.x + enemy.w > enemy.maxX) {
                enemy.x = enemy.maxX - enemy.w
                enemy.vx = -abs(enemy.vx)
            }

            if (rectsOverlap(player.rect(), enemy.rect())) {
                val playerBottom = player.y + player.h
                val enemyTop = enemy.y
                val wasFalling = player.vy > 0f
                if (wasFalling && playerBottom - enemyTop < 28f) {
                    // Stomp enemy
                    enemy.alive = false
                    player.vy = jumpSpeed * 0.55f
                    score += 20
                    playTone(ToneGenerator.TONE_PROP_BEEP2, 100)
                } else {
                    loseLife("Voce foi atingido!")
                    return
                }
            }
        }

        // Goal
        if (rectsOverlap(player.rect(), goal.rect())) {
            levelComplete = true
            score += 50
            playTone(ToneGenerator.TONE_CDMA_ALERT_CALL_GUARD, 150)
            if (currentPhase >= 3) {
                gameWon = true
                saveRecord()
                setStatus("Voce venceu o jogo! Toque em PULAR para reiniciar")
            } else {
                setStatus("Fase $currentPhase concluida! Toque em PULAR para continuar")
            }
        }

        updateCamera()
    }

    private fun resolveHorizontalCollisions() {
        val p = player.rect()
        for (plat in platforms) {
            if (!rectsOverlap(p, plat.rect())) continue
            if (player.vx > 0f) {
                player.x = plat.x - player.w
            } else if (player.vx < 0f) {
                player.x = plat.x + plat.w
            }
            player.vx = 0f
        }
    }

    private fun resolveVerticalCollisions() {
        val p = player.rect()
        for (plat in platforms) {
            if (!rectsOverlap(p, plat.rect())) continue
            if (player.vy > 0f) {
                player.y = plat.y - player.h
                player.vy = 0f
                player.onGround = true
            } else if (player.vy < 0f) {
                player.y = plat.y + plat.h
                player.vy = 0f
            }
        }
    }

    private fun rectsOverlap(a: RectF, b: RectF): Boolean {
        return a.left < b.right && a.right > b.left && a.top < b.bottom && a.bottom > b.top
    }

    private fun loseLife(message: String) {
        lives -= 1
        vibrate(200)
        playTone(ToneGenerator.TONE_CDMA_ABBR_ALERT, 150)
        if (lives <= 0) {
            gameOver = true
            saveRecord()
            setStatus("Game Over! Toque em PULAR para tentar de novo")
        } else {
            setStatus("$message Vidas restantes: $lives")
            resetPlayerPosition()
        }
    }

    private fun resetPlayerPosition() {
        player.x = 80f
        player.y = 100f
        player.vx = 0f
        player.vy = 0f
        player.onGround = false
        cameraX = 0f
    }

    private fun advancePhase() {
        if (currentPhase < 3) {
            currentPhase++
            levelComplete = false
            loadLevel(currentPhase)
            setStatus("Fase $currentPhase")
        } else {
            gameWon = true
        }
    }

    private fun handleEndAction() {
        if (gameWon || gameOver) {
            // Restart from selected phase (startPhase) with fresh state.
            currentPhase = startPhase
            score = 0
            lives = 3
            gameOver = false
            gameWon = false
            levelComplete = false
            loadLevel(currentPhase)
            setStatus("Fase $currentPhase")
        }
    }

    private fun setStatus(message: String) {
        statusMessage = message
        statusTimer = 3.5f
    }

    private fun updateCamera() {
        val target = player.x - (screenW / scale) * 0.35f
        cameraX = max(0f, min(target, worldWidth - (screenW / scale)))
    }

    private fun saveRecord() {
        val prefs = context.getSharedPreferences(MainActivity.PREFS_NAME, Context.MODE_PRIVATE)
        val current = prefs.getInt(MainActivity.KEY_RECORD, 0)
        if (score > current) {
            prefs.edit().putInt(MainActivity.KEY_RECORD, score).apply()
        }
    }

    private fun playTone(tone: Int, durationMs: Int) {
        if (!soundEnabled) return
        try {
            toneGenerator?.startTone(tone, durationMs)
        } catch (_: Throwable) {
            // ignore sound errors
        }
    }

    private fun vibrate(durationMs: Long) {
        try {
            val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val vm = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as VibratorManager
                vm.defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                context.getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                vibrator.vibrate(VibrationEffect.createOneShot(durationMs, VibrationEffect.DEFAULT_AMPLITUDE))
            } else {
                @Suppress("DEPRECATION")
                vibrator.vibrate(durationMs)
            }
        } catch (_: Throwable) {
            // ignore vibration errors
        }
    }

    private fun loadLevel(phase: Int) {
        platforms.clear()
        coins.clear()
        enemies.clear()
        player.w = 52f
        player.h = 72f
        player.vx = 0f
        player.vy = 0f
        player.onGround = false
        resetPlayerPosition()
        levelComplete = false

        when (phase) {
            1 -> buildPhase1()
            2 -> buildPhase2()
            3 -> buildPhase3()
            else -> buildPhase1()
        }
    }

    private fun buildPhase1() {
        worldWidth = 3200f
        paintSky.color = Color.parseColor("#87CEEB")
        // Ground segments (gaps create holes)
        addGround(0f, 900f)
        addGround(1050f, 1750f)
        addGround(1900f, 3200f)

        // Platforms
        platforms.add(Platform(250f, 540f, 220f, 40f))
        platforms.add(Platform(600f, 430f, 200f, 40f))
        platforms.add(Platform(1250f, 520f, 220f, 40f))
        platforms.add(Platform(2100f, 500f, 200f, 40f))
        platforms.add(Platform(2450f, 400f, 180f, 40f))

        // Coins
        coins.add(Coin(320f, 480f))
        coins.add(Coin(670f, 370f))
        coins.add(Coin(1320f, 460f))
        coins.add(Coin(1500f, 560f))
        coins.add(Coin(2160f, 440f))
        coins.add(Coin(2510f, 340f))
        coins.add(Coin(2800f, 560f))

        // Enemies
        enemies.add(Enemy(500f, 604f, 420f, 860f, 90f))
        enemies.add(Enemy(1400f, 604f, 1100f, 1700f, 90f))
        enemies.add(Enemy(2300f, 604f, 1950f, 2700f, 90f))

        goal = Goal(3000f, 520f)
    }

    private fun buildPhase2() {
        worldWidth = 3600f
        paintSky.color = Color.parseColor("#7EC8E3")
        // Ground segments
        addGround(0f, 700f)
        addGround(850f, 1400f)
        addGround(1550f, 2100f)
        addGround(2250f, 2800f)
        addGround(2950f, 3600f)

        // Platforms (more, higher)
        platforms.add(Platform(180f, 520f, 180f, 40f))
        platforms.add(Platform(420f, 420f, 160f, 40f))
        platforms.add(Platform(980f, 500f, 180f, 40f))
        platforms.add(Platform(1200f, 390f, 160f, 40f))
        platforms.add(Platform(1700f, 480f, 180f, 40f))
        platforms.add(Platform(2000f, 360f, 150f, 40f))
        platforms.add(Platform(2400f, 500f, 180f, 40f))
        platforms.add(Platform(2650f, 380f, 160f, 40f))
        platforms.add(Platform(3100f, 460f, 180f, 40f))

        // Coins
        coins.add(Coin(230f, 460f))
        coins.add(Coin(470f, 360f))
        coins.add(Coin(1030f, 440f))
        coins.add(Coin(1250f, 330f))
        coins.add(Coin(1750f, 420f))
        coins.add(Coin(2050f, 300f))
        coins.add(Coin(2450f, 440f))
        coins.add(Coin(2700f, 320f))
        coins.add(Coin(3150f, 400f))

        // Enemies (faster)
        enemies.add(Enemy(350f, 604f, 100f, 660f, 130f))
        enemies.add(Enemy(1100f, 604f, 900f, 1360f, 140f))
        enemies.add(Enemy(1800f, 604f, 1600f, 2060f, 140f))
        enemies.add(Enemy(2500f, 604f, 2300f, 2760f, 150f))
        enemies.add(Enemy(3200f, 604f, 3000f, 3500f, 150f))

        goal = Goal(3400f, 520f)
    }

    private fun buildPhase3() {
        worldWidth = 4000f
        paintSky.color = Color.parseColor("#6BB7D6")
        // Ground segments (more gaps)
        addGround(0f, 600f)
        addGround(760f, 1200f)
        addGround(1380f, 1750f)
        addGround(1920f, 2350f)
        addGround(2520f, 2900f)
        addGround(3080f, 3450f)
        addGround(3600f, 4000f)

        // Platforms
        platforms.add(Platform(150f, 500f, 160f, 40f))
        platforms.add(Platform(360f, 400f, 140f, 40f))
        platforms.add(Platform(900f, 480f, 160f, 40f))
        platforms.add(Platform(1080f, 360f, 140f, 40f))
        platforms.add(Platform(1500f, 470f, 160f, 40f))
        platforms.add(Platform(1700f, 350f, 140f, 40f))
        platforms.add(Platform(2050f, 480f, 160f, 40f))
        platforms.add(Platform(2250f, 360f, 130f, 40f))
        platforms.add(Platform(2650f, 470f, 160f, 40f))
        platforms.add(Platform(2850f, 350f, 130f, 40f))
        platforms.add(Platform(3200f, 460f, 160f, 40f))
        platforms.add(Platform(3400f, 340f, 140f, 40f))

        // Coins
        coins.add(Coin(200f, 440f))
        coins.add(Coin(400f, 340f))
        coins.add(Coin(950f, 420f))
        coins.add(Coin(1120f, 300f))
        coins.add(Coin(1550f, 410f))
        coins.add(Coin(1740f, 290f))
        coins.add(Coin(2100f, 420f))
        coins.add(Coin(2290f, 300f))
        coins.add(Coin(2700f, 410f))
        coins.add(Coin(2890f, 290f))
        coins.add(Coin(3250f, 400f))
        coins.add(Coin(3440f, 280f))

        // Enemies (more and faster)
        enemies.add(Enemy(300f, 604f, 50f, 560f, 150f))
        enemies.add(Enemy(950f, 604f, 800f, 1160f, 170f))
        enemies.add(Enemy(1550f, 604f, 1420f, 1710f, 170f))
        enemies.add(Enemy(2100f, 604f, 1960f, 2310f, 180f))
        enemies.add(Enemy(2700f, 604f, 2560f, 2860f, 190f))
        enemies.add(Enemy(3250f, 604f, 3120f, 3410f, 190f))
        enemies.add(Enemy(3800f, 604f, 3650f, 3960f, 200f))

        goal = Goal(3850f, 520f)
    }

    private fun addGround(startX: Float, endX: Float) {
        val groundTop = 660f
        val groundHeight = worldHeight - groundTop
        platforms.add(Platform(startX, groundTop, endX - startX, groundHeight, isGround = true))
    }

    private fun drawGame(canvas: Canvas) {
        if (screenW == 0f || screenH == 0f) {
            screenW = width.toFloat()
            screenH = height.toFloat()
            scale = screenH / worldHeight
            layoutButtons()
        }

        // Clear
        canvas.drawColor(paintSky.color)

        canvas.save()
        canvas.scale(scale, scale)
        canvas.translate(-cameraX, 0f)

        drawWorld(canvas)

        canvas.restore()

        drawHud(canvas)
        drawControls(canvas)
        drawOverlayMessages(canvas)
    }

    private fun drawWorld(canvas: Canvas) {
        // Decorative hills
        val hillPaint = Paint().apply { color = Color.parseColor("#A5D6A7") }
        for (i in 0..8) {
            val hx = i * 500f
            canvas.drawOval(RectF(hx - 100f, 480f, hx + 260f, 700f), hillPaint)
        }

        // Platforms / ground
        for (plat in platforms) {
            if (plat.isGround) {
                canvas.drawRect(plat.rect(), paintGround)
                val grassRect = RectF(plat.x, plat.y, plat.x + plat.w, plat.y + 28f)
                canvas.drawRect(grassRect, paintGrass)
            } else {
                canvas.drawRect(plat.rect(), paintPlatform)
                val grassRect = RectF(plat.x, plat.y, plat.x + plat.w, plat.y + 10f)
                canvas.drawRect(grassRect, paintGrass)
            }
        }

        // Goal
        val g = goal.rect()
        canvas.drawRect(g.left + 20f, g.top, g.left + 30f, g.bottom, paintGoalPole)
        val flag = RectF(g.left + 30f, g.top, g.left + 90f, g.top + 45f)
        canvas.drawRect(flag, paintGoalFlag)

        // Coins
        for (coin in coins) {
            if (coin.collected) continue
            val r = coin.rect()
            canvas.drawOval(r, paintCoin)
            val inner = Paint().apply { color = Color.parseColor("#FFF59D") }
            canvas.drawOval(RectF(r.left + 6f, r.top + 6f, r.right - 6f, r.bottom - 6f), inner)
        }

        // Enemies
        for (enemy in enemies) {
            if (!enemy.alive) continue
            val r = enemy.rect()
            canvas.drawRoundRect(r, 10f, 10f, paintEnemy)
            // eyes
            canvas.drawCircle(r.left + 12f, r.top + 14f, 4f, paintEnemyEye)
            canvas.drawCircle(r.right - 12f, r.top + 14f, 4f, paintEnemyEye)
            // feet
            val footPaint = Paint().apply { color = Color.parseColor("#B71C1C") }
            canvas.drawRect(r.left + 4f, r.bottom - 6f, r.left + 18f, r.bottom + 4f, footPaint)
            canvas.drawRect(r.right - 18f, r.bottom - 6f, r.right - 4f, r.bottom + 4f, footPaint)
        }

        // Player
        val p = player.rect()
        canvas.drawRoundRect(p, 10f, 10f, paintPlayer)
        // head/face
        canvas.drawRect(p.left + 10f, p.top + 8f, p.right - 10f, p.top + 28f, paintPlayerEye)
        val eyePaint = Paint().apply { color = Color.parseColor("#1565C0") }
        val eyeX = if (player.vx < -1f) p.left + 18f else p.right - 18f
        canvas.drawCircle(eyeX, p.top + 18f, 3.5f, eyePaint)
        // legs
        val legPaint = Paint().apply { color = Color.parseColor("#0D47A1") }
        canvas.drawRect(p.left + 8f, p.bottom - 16f, p.left + 20f, p.bottom, legPaint)
        canvas.drawRect(p.right - 20f, p.bottom - 16f, p.right - 8f, p.bottom, legPaint)
    }

    private fun drawHud(canvas: Canvas) {
        canvas.drawText("Fase: $currentPhase/3", 30f, 55f, paintHudText)
        canvas.drawText("Vidas: $lives", 30f, 100f, paintHudText)
        canvas.drawText("Pontos: $score", 30f, 145f, paintHudText)

        val mode = if (tiltEnabled) "Controle: inclinacao + toque" else "Controle: toque"
        canvas.drawText(mode, 30f, 185f, paintHudSmall)
    }

    private fun drawControls(canvas: Canvas) {
        // Left
        canvas.drawRoundRect(btnLeft, 20f, 20f, paintButton)
        canvas.drawText("<", btnLeft.centerX(), btnLeft.centerY() + 16f, paintButtonText)
        // Right
        canvas.drawRoundRect(btnRight, 20f, 20f, paintButton)
        canvas.drawText(">", btnRight.centerX(), btnRight.centerY() + 16f, paintButtonText)
        // Jump
        canvas.drawRoundRect(btnJump, 20f, 20f, paintButton)
        canvas.drawText("PULO", btnJump.centerX(), btnJump.centerY() + 16f, paintButtonText)

        // Exit button (small, top-right)
        canvas.drawRoundRect(btnAction, 16f, 16f, paintButton)
        val smallText = Paint(paintButtonText).apply { textSize = 30f }
        canvas.drawText("SAIR", btnAction.centerX(), btnAction.centerY() + 10f, smallText)
    }

    private fun drawOverlayMessages(canvas: Canvas) {
        if (statusTimer <= 0f && !gameOver && !gameWon && !levelComplete) return

        val msg = when {
            gameWon -> "VOCE VENCEU! Pontos: $score"
            gameOver -> "GAME OVER - Pontos: $score"
            levelComplete -> "FASE CONCLUIDA!"
            else -> statusMessage
        }
        val sub = when {
            gameWon -> "Toque em PULO para jogar novamente"
            gameOver -> "Toque em PULO para reiniciar"
            levelComplete -> "Toque em PULO para proxima fase"
            statusTimer > 0f -> statusMessage
            else -> ""
        }

        canvas.drawRect(0f, screenH * 0.35f, screenW, screenH * 0.62f, paintOverlay)
        canvas.drawText(msg, screenW / 2f, screenH * 0.46f, paintCenterText)
        if (sub.isNotEmpty() && sub != msg) {
            canvas.drawText(sub, screenW / 2f, screenH * 0.55f, paintCenterSmall)
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        val action = event.actionMasked
        val index = event.actionIndex
        val pointerId = event.getPointerId(index)

        when (action) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> {
                val x = event.getX(index)
                val y = event.getY(index)
                handleTouchDown(pointerId, x, y)
            }
            MotionEvent.ACTION_MOVE -> {
                // Re-evaluate all pointers
                refreshMoveState(event)
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP, MotionEvent.ACTION_CANCEL -> {
                handleTouchUp(pointerId)
                if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                    pointerButtons.clear()
                    moveLeft = false
                    moveRight = false
                }
            }
        }
        return true
    }

    private fun handleTouchDown(pointerId: Int, x: Float, y: Float) {
        when {
            btnLeft.contains(x, y) -> {
                pointerButtons[pointerId] = "left"
                moveLeft = true
            }
            btnRight.contains(x, y) -> {
                pointerButtons[pointerId] = "right"
                moveRight = true
            }
            btnJump.contains(x, y) -> {
                pointerButtons[pointerId] = "jump"
                jumpPressed = true
            }
            btnAction.contains(x, y) -> {
                pointerButtons[pointerId] = "exit"
                (context as? Activity)?.finish()
            }
            else -> {
                // Tap on screen also jumps (convenience)
                if (x > screenW * 0.5f) {
                    pointerButtons[pointerId] = "jump"
                    jumpPressed = true
                } else {
                    pointerButtons[pointerId] = "jump"
                    jumpPressed = true
                }
            }
        }
    }

    private fun handleTouchUp(pointerId: Int) {
        val btn = pointerButtons.remove(pointerId)
        when (btn) {
            "left" -> moveLeft = pointerButtons.values.any { it == "left" }
            "right" -> moveRight = pointerButtons.values.any { it == "right" }
            "jump" -> { /* trigger already consumed */ }
            "exit" -> { /* no-op */ }
        }
    }

    private fun refreshMoveState(event: MotionEvent) {
        // Recompute movement based on where pointers currently are.
        var hasLeft = false
        var hasRight = false
        for (i in 0 until event.pointerCount) {
            val pid = event.getPointerId(i)
            val x = event.getX(i)
            val y = event.getY(i)
            when (pointerButtons[pid]) {
                "left" -> {
                    if (btnLeft.contains(x, y)) {
                        hasLeft = true
                    } else if (btnRight.contains(x, y)) {
                        pointerButtons[pid] = "right"
                        hasRight = true
                    } else {
                        pointerButtons[pid] = ""
                    }
                }
                "right" -> {
                    if (btnRight.contains(x, y)) {
                        hasRight = true
                    } else if (btnLeft.contains(x, y)) {
                        pointerButtons[pid] = "left"
                        hasLeft = true
                    } else {
                        pointerButtons[pid] = ""
                    }
                }
                else -> {
                    // no-op for jump/exit/empty
                }
            }
        }
        moveLeft = hasLeft
        moveRight = hasRight
    }
}

// --- Simple models ---

private data class Player(
    var x: Float = 80f,
    var y: Float = 100f,
    var w: Float = 52f,
    var h: Float = 72f,
    var vx: Float = 0f,
    var vy: Float = 0f,
    var onGround: Boolean = false
) {
    fun rect(): RectF = RectF(x, y, x + w, y + h)
}

private data class Platform(
    val x: Float,
    val y: Float,
    val w: Float,
    val h: Float,
    val isGround: Boolean = false
) {
    fun rect(): RectF = RectF(x, y, x + w, y + h)
}

private data class Coin(
    val x: Float,
    val y: Float,
    val size: Float = 30f,
    var collected: Boolean = false
) {
    fun rect(): RectF = RectF(x, y, x + size, y + size)
}

private data class Enemy(
    var x: Float,
    var y: Float,
    val minX: Float,
    val maxX: Float,
    var speed: Float,
    val w: Float = 48f,
    val h: Float = 40f,
    var vx: Float = speed,
    var alive: Boolean = true
) {
    fun rect(): RectF = RectF(x, y, x + w, y + h)
}

private data class Goal(
    val x: Float,
    val y: Float,
    val w: Float = 100f,
    val h: Float = 140f
) {
    fun rect(): RectF = RectF(x, y, x + w, y + h)
}
