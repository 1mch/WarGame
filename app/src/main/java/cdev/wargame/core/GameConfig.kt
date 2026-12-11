package cdev.wargame.core

import android.graphics.Color

enum class UnitShape {
    SQUARE,
    TRIANGLE,
    CROSS,
    CIRCLE,
    RECTANGLE,
    RHOMBUS,
    ARROW
}

data class Faction(
    val id: Int,
    val name: String,
    val primaryColor: Int,
    val glowColor: Int,
    val darkColor: Int,
    val unitShape: UnitShape = UnitShape.SQUARE
)

object GameConfig {
    // Logical coordinate space: width = 350 (-175 .. +175), height = 600 (-300 .. +300), center = (0, 0)
    const val LOGICAL_WIDTH = 350f
    const val LOGICAL_HALF_WIDTH = 175f

    // Base properties by type (max capacity, radius in logical points, regeneration interval in ms)
    const val BASE_SMALL_MAX_UNITS = 25
    const val BASE_SMALL_RADIUS = 14f
    const val BASE_SMALL_REGEN_MS = 1200L

    const val BASE_MEDIUM_MAX_UNITS = 50
    const val BASE_MEDIUM_RADIUS = 18f
    const val BASE_MEDIUM_REGEN_MS = 1100L

    const val BASE_LARGE_MAX_UNITS = 100
    const val BASE_LARGE_RADIUS = 23f
    const val BASE_LARGE_REGEN_MS = 1000L

    // Unit properties & shape geometry (in logical points where 350 = screen width)
    const val UNIT_RADIUS = 3.5f
    const val UNIT_SHAPE_SIZE_MULTIPLIER = 1.25f
    const val UNIT_RECT_LENGTH_RATIO = 1.15f
    const val UNIT_RECT_WIDTH_RATIO = 0.58f
    const val UNIT_RHOMBUS_LENGTH_RATIO = 1.35f
    const val UNIT_RHOMBUS_WIDTH_RATIO = 0.68f
    const val UNIT_CROSS_ARM_RATIO = 1.10f
    const val UNIT_CROSS_THICKNESS_RATIO = 0.36f
    const val UNIT_ARROW_TIP_RATIO = 1.30f
    const val UNIT_ARROW_WING_BACK_RATIO = 0.95f
    const val UNIT_ARROW_WING_SPAN_RATIO = 0.95f
    const val UNIT_ARROW_CONCAVE_RATIO = 0.30f

    // Player's active unit shape (can be changed by the user in the future)
    var playerUnitShape: UnitShape = UnitShape.SQUARE
    const val UNIT_BORDER_WIDTH = 1.0f // Border width around each unit (rendered as UNIT_BORDER_WIDTH * s)
    val COLOR_UNIT_BORDER = Color.parseColor("#44000000") // Black with alpha 0x44

    const val BASE_SPEED = 50f
    const val SPEED_VARIATION = 0.15f
    const val SPAWN_INTERVAL_MS = 50L
    const val CLASH_DESTROY_CHANCE = 0.90f
    const val CANCEL_SENDING_ON_BASE_CLICK = true

    // Audio configuration
    const val SOUND_REPEAT_COOLDOWN_MS = 55L
    const val SOUND_MASTER_VOLUME = 0.38f

    // Records export to Downloads (.txt)
    const val RECORDS_EXPORT_ENABLED = true
    const val RECORDS_EXPORT_FILE_PREFIX = "wargame_records"
    const val RECORDS_EXPORT_INSTALL_ID_LENGTH = 9

    // Rendering & Refresh Rate parameters
    const val USE_HARDWARE_CANVAS = true
    const val TARGET_MAX_FPS = 120f
    const val MAX_DELTA_TIME_MS = 50f
    const val PAUSE_SURFACE_RENDER_IN_MENU = true
    const val SURFACE_MENU_IDLE_SLEEP_MS = 32L

    // Debug overlay parameters
    const val SHOW_DEBUG_FPS = true
    const val DEBUG_FPS_UPDATE_INTERVAL_MS = 250f
    const val DEBUG_FPS_AVG_WINDOW_MS = 1000L

    // Steering behavior weights & radii (in logical points)
    const val SEEK_WEIGHT = 5.0f
    const val SEPARATION_WEIGHT = 7.5f
    const val SEPARATION_RADIUS = 3.0f * UNIT_RADIUS
    const val BOUNDARY_MARGIN = 14f
    const val BOUNDARY_FORCE = 3.0f
    const val BASE_AVOIDANCE_RADIUS = 35f
    const val BASE_REPEL_WEIGHT = 9.0f
    const val BASE_TANGENT_WEIGHT = 1.5f
    const val OBSTACLE_AVOIDANCE_RADIUS = 30f
    const val OBSTACLE_REPEL_WEIGHT = 11.0f
    const val OBSTACLE_TANGENT_WEIGHT = 2.2f
    const val ATTRACTOR_INFLUENCE_RADIUS = 55f // Extra logical pull range beyond attractor obstacle radius
    const val ATTRACTOR_PULL_WEIGHT = 4.6f     // Must stay below SEEK_WEIGHT so units curve without getting trapped
    const val ATTRACTOR_EJECT_RADIUS_RATIO = 0.95f // Fraction of attractor radius inside which a unit gets flung
    const val ATTRACTOR_EJECT_SPEED_MULT = 3.6f    // Burst velocity multiplier when flung in a random direction
    const val ATTRACTOR_EJECT_DURATION_SEC = 0.45f // Duration over which flung burst velocity decays back to normal
    const val ATTRACTOR_EJECT_COOLDOWN_SEC = 0.90f // Per-unit immunity to attractor pull/fling right after being flung

    // Camera parameters (Intro zoom-in at level start, Outro zoom-out at level end)
    const val CAMERA_START_ZOOM = 0.80f
    const val CAMERA_PLAY_ZOOM = 1.00f
    const val CAMERA_END_ZOOM = 0.80f
    const val CAMERA_INTRO_DURATION_MS = 850f
    const val CAMERA_OUTRO_DURATION_MS = 1400f

    // Level selection & UI timing parameters
    const val DEFAULT_LEVEL_WEIGHT = 100
    const val DEFAULT_STAR_TIME_2_SEC = 60f // <= seconds for 2 stars (1 star = win)
    const val DEFAULT_STAR_TIME_3_SEC = 35f // <= seconds for 3 stars
    const val DEFAULT_SHIELD_MOVES_1 = 28 // <= moves for 1 shield (0 shields if > shieldMoves1)
    const val DEFAULT_SHIELD_MOVES_2 = 18 // <= moves for 2 shields
    const val DEFAULT_SHIELD_MOVES_3 = 10 // <= moves for 3 shields
    const val LEVEL_SELECT_COLUMNS = 3
    const val LEVEL_SELECT_GRID_GAP_DP = 8f
    const val LEVEL_SELECT_HORIZONTAL_PADDING_DP = 12f
    const val LEVEL_SELECT_STAR_ICON_SIZE_DP = 23f
    const val LEVEL_SELECT_SHIELD_ICON_SIZE_DP = 21f
    const val LEVEL_SELECT_BADGE_SPACING_DP = 4f
    const val LEVEL_SELECT_BADGE_VALUE_GAP_DP = 1f
    const val LEVEL_SELECT_CALLOUT_CORNER_DP = 4.5f
    const val LEVEL_SELECT_CALLOUT_ARROW_SIZE_DP = 3.5f
    const val LEVEL_SELECT_RATE_BOX_VPAD_DP = 0.5f
    const val LEVEL_SELECT_WON_GLOW_ALPHA = 0.20f
    val COLOR_LEVEL_SELECT_CARD_BG = Color.parseColor("#141414")
    val COLOR_LEVEL_SELECT_CALLOUT_BG = Color.parseColor("#FFC629")
    val COLOR_LEVEL_SELECT_CALLOUT_EMPTY_BG = Color.parseColor("#282C33")
    const val POWER_BAR_HEIGHT_DP = 12f
    const val POWER_BAR_BORDER_WIDTH_LOGICAL = 2.0f
    const val POWER_BAR_SEGMENT_GAP_LOGICAL = 2.0f
    val COLOR_POWER_BAR_BORDER = Color.parseColor("#141414")
    const val HUD_PAUSE_BUTTON_SIZE_DP = 44f
    const val HUD_PAUSE_BUTTON_ICON_SIZE_DP = 20f
    const val HUD_PAUSE_BUTTON_BG_ALPHA = 0.7f
    const val HUD_PAUSE_BUTTON_TAP_SCALE = 0.80f
    const val HUD_TIMER_FONT_SIZE_SP = 12f
    const val HUD_TIMER_RECORD_FONT_SIZE_SP = 8f
    const val HUD_TIMER_BG_ALPHA = 0.7f
    const val END_LEVEL_MODAL_DELAY_MS = 1500L
    const val MODAL_ANIM_DURATION_MS = 250
    const val MODAL_INITIAL_SCALE = 1.05f
    const val MODAL_BACKDROP_ALPHA = 0.70f
    const val MODAL_TITLE_FONT_SIZE_SP = 24f
    const val MODAL_TITLE_BOTTOM_MARGIN_DP = 24f
    const val MODAL_BUTTON_BG_ALPHA = 0.7f
    const val MODAL_BUTTON_HEIGHT_DP = 52f
    const val MODAL_BUTTON_FONT_SIZE_SP = 16f
    const val MODAL_BUTTON_ICON_SIZE_DP = 18f

    // Bottom Navigation Tab Bar parameters (matching HTML Framer Motion reference)
    const val BOTTOM_TAB_BAR_HEIGHT_DP = 84f
    const val BOTTOM_TAB_ACTIVE_PROTRUDE_DP = 10f
    const val BOTTOM_TAB_ACTIVE_CORNER_RADIUS_DP = 10f
    const val BOTTOM_TAB_PADDING_TOP_DP = 16f
    const val BOTTOM_TAB_ICON_TEXT_GAP_DP = 4f
    const val BOTTOM_TAB_CONTENT_ACTIVE_LIFT_DP = 10f
    const val BOTTOM_TAB_TAP_SCALE = 0.95f
    const val BOTTOM_TAB_TAP_OFFSET_Y_DP = 2f
    const val BOTTOM_TAB_SPRING_STIFFNESS = 500f
    const val BOTTOM_TAB_SPRING_DAMPING_RATIO = 0.67f // Exact match for Framer Motion stiffness=500, damping=30

    // AI decision & tactics parameters
    const val AI_DECISION_MIN_MS = 2000f
    const val AI_DECISION_RANDOM_MS = 1000f
    const val AI_MIN_UNITS_TO_ATTACK = 8
    const val AI_SEND_RATIO_ONE_THIRD = 1f / 3f
    const val AI_SEND_RATIO_TWO_THIRDS = 2f / 3f
    const val AI_SEND_RATIO_ALL = 1.0f
    const val AI_TACTICS_ENABLED = true
    const val AI_DEFENSE_THREAT_MARGIN = 2 // Defend when incoming enemy units + margin >= current garrison + incoming friendlies
    const val AI_COORDINATED_MAX_BASES = 3 // Max bases participating in a single coordinated strike
    const val AI_REAR_SUPPLY_MIN_FILL_RATIO = 0.65f // Rear bases above this fill ratio reinforce frontline bases
    const val AI_OVERSTACK_ENABLED = true // Allow full AI bases to feed frontline allies above maxUnits so sender keeps regenerating
    const val AI_OVERSTACK_TRIGGER_FILL_RATIO = 0.96f // Fill ratio at which a base may overstack a frontline ally
    const val AI_OVERSTACK_MAX_MULT = 3.0f // Soft cap multiplier on target ally's maxUnits for overstacking
    const val AI_AVOID_INTERRUPT_SENDING = true // Avoid overwriting an active outgoing wave unless emergency defense / endgame push
    const val AI_TRAVEL_REGEN_FACTOR = 0.85f // Factor of target base regen during unit flight time accounted for in attack strength
    const val AI_WALL_AWARENESS_ENABLED = true // Factor destructible block barriers into target selection & breach wave sizing
    const val AI_WALL_BREACH_HP_FACTOR = 0.85f // Multiplier on estimated blocking wall HP needed to punch through
    const val AI_ENDGAME_PUSH_ENABLED = true // Trigger coordinated multi-base finishing push when AI holds clear dominance
    const val AI_ENDGAME_ADVANTAGE_RATIO = 1.75f // Total AI units / foreign units ratio that unlocks endgame push
    const val AI_ENDGAME_OVERSTACK_RATIO = 1.45f // Frontline base overstack ratio (unitCount / maxUnits) that unlocks endgame push

    // Per-tactic multipliers & behavioral weights
    const val AI_AGGRESSIVE_INTERVAL_MULT = 0.72f
    const val AI_AGGRESSIVE_MIN_UNITS_MULT = 0.75f
    const val AI_CAUTIOUS_INTERVAL_MULT = 1.25f
    const val AI_CAUTIOUS_MIN_UNITS_MULT = 1.50f
    const val AI_EXPANSIONIST_INTERVAL_MULT = 0.90f
    const val AI_EXPANSIONIST_MIN_UNITS_MULT = 0.85f
    const val AI_OPPORTUNIST_INTERVAL_MULT = 0.88f
    const val AI_OPPORTUNIST_MIN_UNITS_MULT = 0.95f
    const val AI_CHAOTIC_INTERVAL_MIN_MULT = 0.45f
    const val AI_CHAOTIC_INTERVAL_MAX_MULT = 1.55f
    const val AI_CHAOTIC_MIN_UNITS_MULT = 0.70f

    // Base Region (territory polygon) gameplay & visual parameters
    const val REGION_ENEMY_SPEED_MULTIPLIER = 0.5f
    const val NEUTRAL_REGION_SLOWS_UNITS = false
    const val REGION_STROKE_WIDTH = 1.6f
    const val REGION_NEUTRAL_FILL_ALPHA = 20
    const val REGION_OWNED_FILL_ALPHA = 30
    const val REGION_NEUTRAL_STROKE_ALPHA = 60
    const val REGION_OWNED_STROKE_ALPHA = 120

    // Impassable (Blocked) Regions gameplay & visual parameters
    const val BLOCKED_REGION_AVOIDANCE_MARGIN = 18f
    const val BLOCKED_REGION_REPEL_WEIGHT = 14.0f
    const val BLOCKED_REGION_TANGENT_WEIGHT = 2.5f
    const val BLOCKED_REGION_FILL_ALPHA = 0
    const val BLOCKED_REGION_SHOW_BORDER = false
    const val BLOCKED_REGION_STROKE_ALPHA = 185
    const val BLOCKED_REGION_STROKE_WIDTH = 2.0f
    const val BLOCKED_REGION_HATCH_SPACING = 7.0f
    const val BLOCKED_REGION_HATCH_STROKE_WIDTH = 4.0f
    const val BLOCKED_REGION_HATCH_ALPHA = 80
    const val BLOCKED_REGION_HATCH_ANIM_ENABLED = true
    const val BLOCKED_REGION_HATCH_SCROLL_SPEED = 0.10f // Hatch cycles per second (1.0 = shifts by 1 spacing per second)
    val COLOR_BLOCKED_REGION = Color.parseColor("#FF3366")
    const val TETHER_STROKE_WIDTH = 10.0f
    const val TETHER_ALPHA = 200
    val COLOR_TETHER_VALID = Color.parseColor("#FFC629")
    val COLOR_TETHER_BLOCKED = Color.parseColor("#B85C66")

    // Obstacles visual & animation parameters (concentric rings: red expanding outward = repulsor, green shrinking inward = attractor)
    const val OBSTACLE_TYPE_ATTRACTOR = "attractor"
    const val OBSTACLE_SIDES = 6
    const val OBSTACLE_ROTATION_ENABLED = true
    const val OBSTACLE_ROT_SPEED_MIN_DEG = 8f
    const val OBSTACLE_ROT_SPEED_MAX_DEG = 16f
    const val OBSTACLE_RING_ANIM_ENABLED = true
    const val OBSTACLE_RING_SPACING = 5.5f         // Equal logical spacing between concentric circles
    const val OBSTACLE_RING_STROKE_WIDTH = 2.0f    // Equal logical stroke width for all concentric circles
    const val OBSTACLE_RING_ALPHA = 125            // Peak alpha (0..255) for concentric circles
    const val OBSTACLE_RING_SPEED = 0.55f          // Cycles per second (1.0 = shifts by 1 spacing per second)
    const val OBSTACLE_INNER_CLIP_RATIO = 1f
    val COLOR_OBSTACLE_FILL = Color.parseColor("#0A0A0A")
    val COLOR_OBSTACLE_RING = Color.parseColor("#2A2E36")
    val COLOR_OBSTACLE_HATCH = COLOR_BLOCKED_REGION
    val COLOR_OBSTACLE_ATTRACTOR = Color.parseColor("#22C55E")
    val COLOR_OBSTACLE_ARCS = Color.argb(145, 130, 140, 155)

    // Destructible Block Regions (grid of breakable squares spawned inside polygon; polygon itself is hidden)
    const val DESTRUCTIBLE_BLOCK_SIZE = 6.0f
    const val DESTRUCTIBLE_BLOCK_GAP = 2.0f
    const val DESTRUCTIBLE_BLOCK_DEFAULT_HP = 1
    const val DESTRUCTIBLE_BLOCK_MIN_HP_SCALE = 0.35f
    const val DESTRUCTIBLE_BLOCK_DEFAULT_ALIGN_X = "block" // "block" = 1 block centered, "gap" = gap centered (left/right)
    const val DESTRUCTIBLE_BLOCK_DEFAULT_ALIGN_Y = "block" // "block" = 1 block centered, "gap" = gap centered (top/bottom)
    const val DESTRUCTIBLE_BLOCK_DEFAULT_ORIGIN_MODE = "physical" // "physical" = polygon bbox center, "logical" = region (x, y) pivot
    const val DESTRUCTIBLE_BLOCK_DEFAULT_STAGGER_AXIS = "none" // "none", "horizontal", "vertical"
    const val DESTRUCTIBLE_BLOCK_DEFAULT_STAGGER_PARITY = "odd" // "odd" or "even"
    const val DESTRUCTIBLE_BLOCK_CORNER_RADIUS = 1.0f
    const val DESTRUCTIBLE_BLOCK_STROKE_WIDTH = 0.0f
    const val DESTRUCTIBLE_BLOCK_FILL_ALPHA = 215
    const val DESTRUCTIBLE_BLOCK_STROKE_ALPHA = 255
    val COLOR_DESTRUCTIBLE_BLOCK_FILL = Color.parseColor("#49505a")
    val COLOR_DESTRUCTIBLE_BLOCK_STROKE = Color.parseColor("#94A3B8")

    // Destructible blocks level-start appear animation ("auto" = random or directional wave, "random", "wave")
    const val DESTRUCTIBLE_INTRO_ENABLED = true
    const val DESTRUCTIBLE_INTRO_MODE = "auto"
    const val DESTRUCTIBLE_INTRO_START_DELAY_MS = 100f // Overall initial delay before reveal starts
    const val DESTRUCTIBLE_INTRO_SPREAD_MS = 2500f // Overall wave / random spread duration
    const val DESTRUCTIBLE_INTRO_BLOCK_DELAY_MIN_MS = 0f // Extra per-block random delay min
    const val DESTRUCTIBLE_INTRO_BLOCK_DELAY_MAX_MS = 180f // Extra per-block random delay max
    const val DESTRUCTIBLE_INTRO_POP_DURATION_MIN_MS = 280f // Per-block pop-in duration min
    const val DESTRUCTIBLE_INTRO_POP_DURATION_MAX_MS = 950f // Per-block pop-in duration max

    // Destructible blocks idle pulse (occasional random block smoothly shrinks and returns)
    const val DESTRUCTIBLE_IDLE_ANIM_ENABLED = true
    const val DESTRUCTIBLE_IDLE_ANIM_INTERVAL_MIN_MS = 1000f // Min ms between random block shrink pulses
    const val DESTRUCTIBLE_IDLE_ANIM_INTERVAL_MAX_MS = 9000f // Max ms between random block shrink pulses
    const val DESTRUCTIBLE_SHRINK_MIN_SCALE = 0.20f // Minimum scale at peak shrink (0..1)
    const val DESTRUCTIBLE_SHRINK_DURATION_MS = 1500f // Total shrink + return duration in ms

    // Living background particle parameters
    const val BG_PARTICLE_COUNT = 35
    const val BG_PARTICLE_MIN_SIZE = 1.4f
    const val BG_PARTICLE_MAX_SIZE = 3.2f
    const val BG_PARTICLE_MIN_ROT_SPEED_DEG = 25f
    const val BG_PARTICLE_MAX_ROT_SPEED_DEG = 95f

    // Rotating square particle system & destructible block hit burst parameters
    const val PARTICLE_DEFAULT_DRAG = 2.8f
    const val PARTICLE_MAX_COUNT = 450
    const val BLOCK_HIT_PARTICLE_COUNT = 5
    const val BLOCK_HIT_PARTICLE_SPEED_MIN = 25f
    const val BLOCK_HIT_PARTICLE_SPEED_MAX = 85f
    const val BLOCK_HIT_PARTICLE_SIZE_MIN = 1.8f
    const val BLOCK_HIT_PARTICLE_SIZE_MAX = 3.4f
    const val BLOCK_HIT_PARTICLE_LIFE_MIN_MS = 200f
    const val BLOCK_HIT_PARTICLE_LIFE_MAX_MS = 400f
    const val BLOCK_HIT_PARTICLE_ROT_SPEED_MIN_DEG = -180f
    const val BLOCK_HIT_PARTICLE_ROT_SPEED_MAX_DEG = 180f

    // Unit clash residuals (small colored squares that spray out on unit death and stay on the battlefield)
    const val RESIDUALS_ENABLED = true
    const val RESIDUAL_COUNT_MIN = 1
    const val RESIDUAL_COUNT_MAX = 4
    const val RESIDUAL_SIZE_MIN = 2.0f
    const val RESIDUAL_SIZE_MAX = 4.0f
    const val RESIDUAL_SPEED_MIN = 30f
    const val RESIDUAL_SPEED_MAX = 200f
    const val RESIDUAL_DRAG = 4.5f
    const val RESIDUAL_ALPHA = 155
    const val RESIDUAL_MAX_COUNT = 1200
    const val RESIDUAL_FADE_ENABLED = true
    const val RESIDUAL_HOLD_MIN_MS = 1000f
    const val RESIDUAL_HOLD_MAX_MS = 8000f
    const val RESIDUAL_FADE_DURATION_MIN_MS = 1200f
    const val RESIDUAL_FADE_DURATION_MAX_MS = 4500f

    // FeedbackRing visual effect parameters
    const val FEEDBACK_RINGS_ENABLED = true
    const val FEEDBACK_RING_MAX_COUNT = 200
    const val FEEDBACK_RING_DEFAULT_DURATION_MS = 450f
    const val FEEDBACK_RING_DEFAULT_STROKE_WIDTH = 2.5f

    // Unit-enters-base FeedbackRing parameters (centered at exact unit entry point)
    const val UNIT_BASE_ENTRY_RING_START_RADIUS = 1.5f
    const val UNIT_BASE_ENTRY_RING_END_RADIUS = 11.0f
    const val UNIT_BASE_ENTRY_RING_DURATION_MS = 240f
    const val UNIT_BASE_ENTRY_RING_START_ALPHA = 0.85f
    const val UNIT_BASE_ENTRY_RING_END_ALPHA = 0f
    const val UNIT_BASE_ENTRY_RING_START_STROKE = 2.0f
    const val UNIT_BASE_ENTRY_RING_END_STROKE = 0.3f

    // Attractor-ejects-unit FeedbackRing parameters (unit faction color ring at fling point)
    const val ATTRACTOR_EJECT_RING_START_RADIUS = 2.0f
    const val ATTRACTOR_EJECT_RING_END_RADIUS = 13.0f
    const val ATTRACTOR_EJECT_RING_DURATION_MS = 280f
    const val ATTRACTOR_EJECT_RING_START_ALPHA = 0.90f
    const val ATTRACTOR_EJECT_RING_END_ALPHA = 0f
    const val ATTRACTOR_EJECT_RING_START_STROKE = 2.2f
    const val ATTRACTOR_EJECT_RING_END_STROKE = 0.3f

    // Base Capture visual effect parameters (double shockwave ring + flash + pop bounce + subtle shake)
    const val BASE_CAP_RING_BG_STROKE_WIDTH = 3.0f // Inner capacity ring thickness (also inset gap from outer base edge)
    const val BASE_CAP_RING_STROKE_WIDTH = 3.0f // Inner capacity ring thickness (also inset gap from outer base edge)
    const val BASE_CAP_RING_BG_ALPHA = 0 // Black track alpha (0..255) inside base
    val COLOR_BASE_CAP_RING_BG = Color.BLACK
    const val BASE_GLOW_ENABLED = true // Subtle radial glow behind owned (non-neutral) bases
    const val BASE_GLOW_RADIUS_MULT = 2.5f // Glow radius as multiple of base.radius
    const val BASE_GLOW_ALPHA = 52 // Peak center alpha (0..255) fading smoothly to transparent
    const val BASE_SELECTED_HIGHLIGHT_RADIUS_MULT = 2.0f // Selected base background fill circle radius as multiple of base.radius
    const val BASE_SELECTED_HIGHLIGHT_ALPHA = 40 // Selected base background fill circle alpha (0..255)
    const val BASE_SELECTED_HIGHLIGHT_PULSE_RADIUS_AMP = 0.22f // Pulse radius amplitude as multiple of base.radius
    const val BASE_SELECTED_HIGHLIGHT_PULSE_ALPHA_AMP = 15 // Pulse alpha amplitude (+/- around BASE_SELECTED_HIGHLIGHT_ALPHA)
    const val BASE_SELECTED_HIGHLIGHT_PULSE_SPEED_MS = 160.0 // Pulse speed divisor for sin(now / speed)
    const val BASE_CAPTURE_EFFECT_ENABLED = true
    const val BASE_CAPTURE_POP_DURATION_MS = 320f
    const val BASE_CAPTURE_POP_SCALE = 0.22f
    const val BASE_CAPTURE_FLASH_END_RADIUS_MULT = 1.9f
    const val BASE_CAPTURE_FLASH_DURATION_MS = 260f
    const val BASE_CAPTURE_FLASH_START_ALPHA = 0.45f
    const val BASE_CAPTURE_RING1_START_RADIUS_MULT = 0.9f
    const val BASE_CAPTURE_RING1_END_RADIUS_MULT = 2.8f
    const val BASE_CAPTURE_RING1_DURATION_MS = 420f
    const val BASE_CAPTURE_RING1_START_ALPHA = 0.95f
    const val BASE_CAPTURE_RING1_START_STROKE = 4.5f
    const val BASE_CAPTURE_RING1_END_STROKE = 0.4f
    const val BASE_CAPTURE_RING2_DELAY_MS = 95f
    const val BASE_CAPTURE_RING2_START_RADIUS_MULT = 1.0f
    const val BASE_CAPTURE_RING2_END_RADIUS_MULT = 3.6f
    const val BASE_CAPTURE_RING2_DURATION_MS = 480f
    const val BASE_CAPTURE_RING2_START_ALPHA = 0.65f
    const val BASE_CAPTURE_RING2_START_STROKE = 2.6f
    const val BASE_CAPTURE_RING2_END_STROKE = 0.2f
    const val BASE_CAPTURE_SHAKE_ENABLED = true
    const val BASE_CAPTURE_SHAKE_INTENSITY = 2.2f
    const val BASE_CAPTURE_SHAKE_DURATION_MS = 180f

    // Base Capture perimeter arc-text animation (Inter Black: right tangent -> 12 o'clock -> wrap CCW to 9 o'clock -> slide down exit)
    const val CAPTURE_ARC_TEXT_ENABLED = true
    const val CAPTURE_ARC_TEXT_ONLY_ENEMY = true         // Trigger CAPTURED only when player captures an enemy (non-neutral) base
    const val CAPTURE_ARC_TEXT_LOST_ENABLED = true       // Also trigger LOST when an enemy captures a player base
    const val CAPTURE_ARC_TEXT_LOST_USE_ENEMY_COLOR = true // Use the capturing enemy faction's color for LOST (false = COLOR_CAPTURE_ARC_TEXT_LOST)
    const val CAPTURE_ARC_TEXT_LABEL = "CAPTURED"
    const val CAPTURE_ARC_TEXT_LOST_LABEL = "LOST"
    const val CAPTURE_ARC_TEXT_RADIUS_OFFSET = 11.0f     // Extra logical radius beyond base.radius (clears outer capacity ring)
    const val CAPTURE_ARC_TEXT_ENTRY_DIST = 52f          // Logical distance right of 12 o'clock where letters enter
    const val CAPTURE_ARC_TEXT_EXIT_DIST = 46f           // Logical distance below 9 o'clock where letters slide off on exit
    const val CAPTURE_ARC_TEXT_SPAN_DEG = 90f            // Perimeter arc span from 12 o'clock (-90°) to 9 o'clock (-180°)
    const val CAPTURE_ARC_TEXT_SIZE = 7.4f               // Logical font size for each letter (Inter Black)
    const val CAPTURE_ARC_TEXT_LETTER_SPACING = 1.1f     // Extra logical kerning gap between consecutive letters
    const val CAPTURE_ARC_TEXT_LETTER_STAGGER_MS = 42f   // Enter delay between consecutive letters
    const val CAPTURE_ARC_TEXT_LETTER_TRAVEL_MS = 430f   // Enter travel duration per letter (with easeOutBack)
    const val CAPTURE_ARC_TEXT_OVERSHOOT = 1.5f         // easeOutBack overshoot strength (0 = no overshoot)
    const val CAPTURE_ARC_TEXT_HOLD_MS = 920f            // Hold duration after last letter settles
    const val CAPTURE_ARC_TEXT_HOLD_DRIFT_DEG = 10f      // Subtle CCW angular drift during hold so text stays alive
    const val CAPTURE_ARC_TEXT_GLINT_DURATION_MS = 340f  // White glint sweep duration right after word completes
    const val CAPTURE_ARC_TEXT_EXIT_STAGGER_MS = 32f     // Exit delay between consecutive letters sliding off 9 o'clock
    const val CAPTURE_ARC_TEXT_EXIT_DURATION_MS = 380f   // Exit slide-off duration per letter
    const val CAPTURE_ARC_TEXT_BG_ALPHA = 150            // Subtle dark backing arc alpha behind letters (0 = off)
    val COLOR_CAPTURE_ARC_TEXT = Color.parseColor("#FFC629")
    val COLOR_CAPTURE_ARC_TEXT_LOST = Color.parseColor("#ef587e")
    val COLOR_CAPTURE_ARC_TEXT_BG = Color.parseColor("#101010")

    // Base hit shake parameters (subtle local jolt when a unit enters a base)
    const val BASE_HIT_SHAKE_ENABLED = true
    const val BASE_HIT_SHAKE_HOSTILE_INTENSITY = 2.0f
    const val BASE_HIT_SHAKE_FRIENDLY_INTENSITY = 0.9f
    const val BASE_HIT_SHAKE_DURATION_MS = 120f

    // Floating in-game notifications parameters
    const val NOTIFICATIONS_ENABLED = true
    const val NOTIFICATION_MAX_COUNT = 60
    const val NOTIFICATION_POP_IN_MS = 120f
    const val NOTIFICATION_START_SCALE = 0.72f

    // Unit-dispatch floating notification (pops upward above the target base)
    const val DISPATCH_NOTIF_ENABLED = true
    const val DISPATCH_NOTIF_OFFSET_Y = 14.0f // Extra logical gap above target.radius
    const val DISPATCH_NOTIF_TEXT_SIZE = 10.5f
    const val DISPATCH_NOTIF_ROUNDED = true
    const val DISPATCH_NOTIF_CORNER_RADIUS = 8.0f
    const val DISPATCH_NOTIF_PADDING_X = 12.0f
    const val DISPATCH_NOTIF_PADDING_Y = 6.5f
    const val DISPATCH_NOTIF_VELOCITY_Y = -65.0f
    const val DISPATCH_NOTIF_FRICTION = 2.5f
    const val DISPATCH_NOTIF_HOLD_MS = 500f
    const val DISPATCH_NOTIF_FADE_MS = 500f
    const val DISPATCH_NOTIF_BG_ALPHA = 1.0f
    const val DISPATCH_NOTIF_BORDER_WIDTH = 0.0f
    val COLOR_DISPATCH_NOTIF_BG = Color.parseColor("#252525")
    val COLOR_DISPATCH_NOTIF_TEXT = Color.parseColor("#ffffff")
    val COLOR_DISPATCH_NOTIF_BORDER = Color.parseColor("#FFC629")

    // Visual colors & battlefield background dot-grid (cut out around bases/obstacles, tinted near owned bases)
    val COLOR_BACKGROUND = Color.parseColor("#101010")
    val COLOR_GRID = Color.argb(8, 255, 255, 255)
    const val BG_DOT_COLUMNS = 35 // Number of dots across logical screen width
    const val BG_DOT_GRID_SPACING = LOGICAL_WIDTH / BG_DOT_COLUMNS
    const val BG_DOT_SIZE = 1.4f // Logical square dot size (rendered as BG_DOT_SIZE * s)
    val COLOR_BG_DOT = Color.argb(8, 255, 255, 255)
    const val BG_DOT_BASE_CLEAR_MARGIN = 14.0f // Extra logical margin around base.radius where dots are hidden
    const val BG_DOT_OBSTACLE_CLEAR_MARGIN = 12.0f // Extra logical margin around obstacle.radius where dots are hidden
    const val BG_DOT_BLOCKED_CLEAR_MARGIN = 6.0f // Extra logical margin around blockedRegion polygons where dots are hidden
    const val BG_DOT_DESTRUCTIBLE_CLEAR_MARGIN = 6.0f // Extra logical margin around destructibleRegion polygons where dots are hidden
    const val BG_DOT_BASE_TINT_RANGE = 65.0f // Logical distance beyond clear margin where dots fade into owned base color
    const val BG_DOT_BASE_TINT_MAX_ALPHA = 95 // Max alpha of tinted dots closest to an owned base
    const val BG_DOT_BASE_SCALE_MAX_UNITS = 100f // Unit count in base for maximum dot enlargement (0 units = 0%)
    const val BG_DOT_BASE_SCALE_MAX_ADD = 2.0f // Max extra scale fraction (+1.0f = +100% size at max units right next to base)
    const val BG_DOT_PULSE_ENABLED = true // Subtle random background dots gently scale up and back down
    const val BG_DOT_PULSE_MAX_ACTIVE = 14
    const val BG_DOT_PULSE_SPAWN_INTERVAL_MS = 180L
    const val BG_DOT_PULSE_DURATION_MS = 1400f
    const val BG_DOT_PULSE_SCALE_ADD = 1.6f // Max extra scale fraction at pulse peak (sin curve 0 -> 1 -> 0)
    const val BG_DOT_PULSE_ALPHA_BOOST = 42 // Extra alpha added at pulse peak for subtle shimmer

    // Background dot shockwave ripple on base capture
    const val BG_DOT_SHOCKWAVE_ENABLED = true
    const val BG_DOT_SHOCKWAVE_MAX_RADIUS = 175f
    const val BG_DOT_SHOCKWAVE_BAND = 26f
    const val BG_DOT_SHOCKWAVE_DURATION_MS = 950f
    const val BG_DOT_SHOCKWAVE_ALPHA = 135
    const val BG_DOT_SHOCKWAVE_SCALE_ADD = 1.5f

    val COLOR_GOLD = Color.parseColor("#FFC629")

    val FACTIONS = mapOf(
        0 to Faction(0, "Neutral", Color.parseColor("#313131"), Color.parseColor("#303336"), Color.parseColor("#303336"), UnitShape.TRIANGLE),
        1 to Faction(1, "Player", Color.parseColor("#FFC629"), Color.parseColor("#FFC629"), Color.parseColor("#FFC629"), UnitShape.TRIANGLE),
        2 to Faction(2, "Pink", Color.parseColor("#c571b4"), Color.parseColor("#bc49a5"), Color.parseColor("#bc49a5"), UnitShape.TRIANGLE),
        3 to Faction(3, "Purple", Color.parseColor("#7e46b2"), Color.parseColor("#8449bc"), Color.parseColor("#8449bc"), UnitShape.TRIANGLE),
        4 to Faction(4, "Azure", Color.parseColor("#49b0bc"), Color.parseColor("#49bcbc"), Color.parseColor("#49bcbc"), UnitShape.TRIANGLE),
        5 to Faction(5, "Green", Color.parseColor("#84bc49"), Color.parseColor("#84bc49"), Color.parseColor("#84bc49"), UnitShape.TRIANGLE),
        6 to Faction(6, "Orange", Color.parseColor("#aa8151"), Color.parseColor("#bc8649"), Color.parseColor("#bc8649"), UnitShape.TRIANGLE)
    )

    fun getFaction(ownerId: Int): Faction {
        return FACTIONS[ownerId] ?: FACTIONS[0]!!
    }

    fun getUnitShape(ownerId: Int): UnitShape {
        return if (ownerId == 1) playerUnitShape else getFaction(ownerId).unitShape
    }
}
