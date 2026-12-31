package com.astrum.pcrd.impl.config;

import java.util.List;
import java.util.function.Predicate;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.neoforge.common.ModConfigSpec;
import org.jetbrains.annotations.ApiStatus;

/**
 * Server-side configuration (spec §8.2), registered as {@link ModConfig.Type#SERVER}.
 *
 * <h2>Why SERVER and not COMMON</h2>
 * Everything here changes how damage, charge and ally selection are computed, and the server is the
 * only side that computes them. {@code SERVER} is also <b>per-save-capable</b>: the file is generated
 * in {@code config/astrum-server.toml} ({@code FMLPaths.CONFIGDIR}), and a pack author can override it
 * for one world by placing the same-named file under {@code <save>/serverconfig/}, which the loader
 * prefers when it already exists (spec §8.1.1). The value therefore cannot fork per dimension the way
 * {@code SavedData} would (spec §8.1, §7).
 *
 * <h2>Config values are handles, never copies (spec §8.4 guardrail 1)</h2>
 * The fields below are {@link ModConfigSpec.ConfigValue} handles. They do not hold a number: a
 * caller writes {@code ServerConfig.BALANCE.diminishingBase.get()} <em>where it needs the value</em>,
 * every time. Nothing is copied into a {@code static double}, because that copy is exactly the bug
 * the spec warns about — read before the file loads it would freeze the default forever, and after
 * a reload it would ignore the operator's edit. {@code ConfigValue.get()} is itself reload-aware:
 * NeoForge clears its internal cache whenever the config is (re)loaded.
 *
 * <h2>Two clamp layers, on purpose (spec §8.4 guardrail 2)</h2>
 * Numeric options are declared with {@code defineInRange}, so a hand-edited file cannot carry an
 * absurd value past load. The kernel re-clamps anyway
 * ({@link com.astrum.pcrd.impl.config.Balance#clampBase(double)}), because the kernel is also called
 * from code paths with no config at all — and it is the layer {@code BalanceTest} can prove. There
 * is a second, less obvious reason not to use the plain {@code define(path, 1.0)} overload: its
 * validator demands exactly {@code Double}, so an operator writing the TOML literal {@code 1} would
 * have the option silently reset to its default. {@code defineInRange} accepts any {@code Number}.
 */
@ApiStatus.Internal
public final class ServerConfig {

    /** The whole {@code astrum-server.toml} spec. */
    public static final ModConfigSpec SPEC;

    /** {@code [balance]} — diminishing returns. */
    public static final BalanceOptions BALANCE;

    /** {@code [ub]} — charge gain and the per-character cooldown length. */
    public static final UbOptions UB;

    /** {@code [multiplayer]} — ally selection and the area-charge guards. */
    public static final MultiplayerOptions MULTIPLAYER;

    /** {@code [world]} — Guildhouse islands, Clan Battle dimension, warmup, protection & sleep sync. */
    public static final WorldOptions WORLD;

    /** {@code [weapon]} — signature weapon anti-strip and anti-silence protection toggles. */
    public static final WeaponOptions WEAPON;

    static {
        ModConfigSpec.Builder builder = new ModConfigSpec.Builder();
        BALANCE = new BalanceOptions(builder);
        UB = new UbOptions(builder);
        MULTIPLAYER = new MultiplayerOptions(builder);
        WORLD = new WorldOptions(builder);
        WEAPON = new WeaponOptions(builder);
        SPEC = builder.build();
    }

    private ServerConfig() {
    }

    /**
     * Registers this file for the given mod.
     *
     * @param container the mod whose {@code config/astrum-server.toml} this becomes (spec §8.1.1)
     */
    public static void register(ModContainer container) {
        container.registerConfig(ModConfig.Type.SERVER, SPEC);
    }

    /**
     * {@code [balance]} section: the two knobs that shape how much a wheel is worth — the
     * same-dimension falloff, and how long a stack survives.
     *
     * <p>Named {@code BalanceOptions} rather than {@code Balance} so it cannot be confused with the
     * arithmetic kernel of the same package; the field keeps the plan's {@code BALANCE} name.
     *
     * <p>{@code stackTtlTicks} lives here rather than in a section of its own because it is a
     * <em>pacing</em> number, the same kind as the decay factor (spec §4.4 asks for a configurably
     * lazy stack lifetime; §8.2's table has no section for it). It is deliberately not a new top-level
     * section: {@code ConfigDefaultsTest.noKeysBeyondSpec} pins the file's top-level shape to the
     * spec's tables, and a new section would be a spec change rather than a new option.
     */
    public static final class BalanceOptions {

        /** Master switch for same-dimension diminishing returns. */
        public final ModConfigSpec.BooleanValue enableDiminishingReturns;

        /** Decay factor; {@code 0.7} means the second same-dimension slot gets 70%. */
        public final ModConfigSpec.DoubleValue diminishingBase;

        /**
         * How long a stack survives without a new hit, in ticks.
         *
         * <p>The only stack number the datapack does not declare: the hook says what the cap is and
         * what a detonation is worth, while "how long is a stack alive" is a pacing decision an
         * operator owns. Read at the point of use by {@code StackRuntime.ttlTicks()} on every stack
         * read — never copied into a constant, because a copy taken before the file loads would freeze
         * the default forever (spec §8.4 guardrail 1).
         *
         * <p>The lower bound is {@code 1}, not {@code 0}: a ttl of zero would mean every stack is born
         * expired, silently turning {@code stack}/{@code detonate} into dead data.
         * {@code StackKernel.isExpired} also treats a non-positive ttl as expired, so a hand-edited
         * file cannot produce a stack that lives forever either.
         */
        public final ModConfigSpec.IntValue stackTtlTicks;

        /**
         * How long a {@code combo_n} chain survives a gap between hits, in ticks.
         *
         * <p>A chain is "consecutive hits", which needs a definition of consecutive: any gap of this
         * many ticks or more starts a new chain. Like {@link #stackTtlTicks} it is read at the point of
         * use ({@code TriggerRuntime.comboWindowTicks()}) and never cached, and it is judged only when
         * the player next hits something — no timer, no tick listener.
         *
         * <p>The lower bound is {@code 1}: a window of zero would mean no chain can ever span two hits,
         * which would silently disable every {@code combo_n} hook rather than merely shortening it.
         */
        public final ModConfigSpec.IntValue comboWindowTicks;

        private BalanceOptions(ModConfigSpec.Builder builder) {
            builder.push("balance");
            enableDiminishingReturns = builder
                    .comment(" 同维度递减开关（关掉后每个槽位都是 ×1.0）")
                    .define("enableDiminishingReturns", true);
            diminishingBase = builder
                    .comment(" 倍率 = base^(n-1)；范围按规格 §8.2 钉在 [0.1, 1.0]，填 0 或 2.0 会被拉回边界")
                    .defineInRange("diminishingBase", 0.7, Balance.MIN_MULTIPLIER, Balance.MAX_MULTIPLIER);
            stackTtlTicks = builder
                    .comment(" 叠层在没有新命中后存活多久（tick）；只在该实体被再次命中时判定，不做 tick 轮询")
                    .defineInRange("stackTtlTicks", 100, 1, 72_000);
            comboWindowTicks = builder
                    .comment(" combo_n 连击链允许的间隔（tick）；超过即重新计数，只在命中时判定，不做 tick 轮询")
                    .defineInRange("comboWindowTicks", 40, 1, 72_000);
            builder.pop();
        }
    }

    /**
     * {@code [ub]} section: how fast the gauge fills and how long <b>each character's own</b> cooldown
     * lasts.
     */
    public static final class UbOptions {

        /**
         * Cooldown length, per character (「每个角色UB的CD不共享」).
         *
         * <p>Still one number, and still the same config key: the human asked for the <em>timers</em> to
         * be independent, not for a length per character. Each cast arms the casting character's own
         * deadline at {@code now + this}, so two characters cool independently but for the same length.
         * The key keeps its old name because renaming a config key would silently reset every server's
         * tuned value back to the default.
         *
         * <p>The gauge is still one shared bar (spec §5.4: one bar, still charges during cooldown), which
         * is why casting A still drains it for B — see {@code UbCharge}.
         */
        public final ModConfigSpec.IntValue ubGlobalCooldownTicks;

        /** Charge per point of damage dealt. */
        public final ModConfigSpec.DoubleValue ubChargePerDamage;

        /** Charge per point of damage taken (deliberately about a third of dealt). */
        public final ModConfigSpec.DoubleValue ubChargePerDamageTaken;

        /** Flat charge for a kill. */
        public final ModConfigSpec.DoubleValue ubChargePerKill;

        /**
         * Trickle charge per second, so the gauge is never permanently stuck.
         *
         * <p>Paid by {@code impl.ub.PassiveCharge} on {@code PlayerTickEvent.Post} — an event the engine
         * posts per player, not a polling loop — so a player who never fights still gets their ultimate
         * back. It is read lazily at that call site, like every other value here, and {@code 0} is a
         * supported setting that turns the trickle off (spec §5.4, §8.4).
         */
        public final ModConfigSpec.DoubleValue ubChargePerSecond;

        private UbOptions(ModConfigSpec.Builder builder) {
            builder.push("ub");
            ubGlobalCooldownTicks = builder
                    .comment(" UB 冷却长度（tick），每个角色各自计时、互不共享；CD 期间照常充能。0 = 无冷却",
                            " 同一个数字对所有角色生效：想改某个角色的长度，用数据包而不是这里")
                    .defineInRange("ubGlobalCooldownTicks", 100, 0, 72_000);
            ubChargePerDamage = builder
                    .comment(" 每点造成伤害的充能")
                    .defineInRange("ubChargePerDamage", 1.0, 0.0, 100.0);
            ubChargePerDamageTaken = builder
                    .comment(" 每点受到伤害的充能（约为主系数的 1/3）")
                    .defineInRange("ubChargePerDamageTaken", 0.33, 0.0, 100.0);
            ubChargePerKill = builder
                    .comment(" 击杀固定充能")
                    .defineInRange("ubChargePerKill", 20.0, 0.0, 100.0);
            ubChargePerSecond = builder
                    .comment(" 每秒自然回复充能（兜底）：在线即生效，不需要战斗；0 = 关闭",
                            " 每 tick 只累积、攒满 1 点才入账，小数余数不会丢")
                    .defineInRange("ubChargePerSecond", 0.2, 0.0, 100.0);
            builder.pop();
        }
    }

    /**
     * {@code [multiplayer]} section: who counts as an ally, and the two guards that stop N players
     * carrying the same character from charging each other in a loop (spec §7.4).
     */
    public static final class MultiplayerOptions {

        /** Accepted values of {@link #allyMode}. */
        public static final List<String> ALLY_MODES = List.of("ALL_PLAYERS", "SAME_TEAM_ONLY");

        /**
         * Documented default of {@link #areaChargePairCooldownTicks}.
         *
         * <p>A named constant rather than a literal repeated in the definition and in
         * {@code AreaChargeBudget}'s no-config fallback: the fallback exists for the one moment no
         * loaded file can answer (a unit test, or a call before the config is loaded), and it must
         * agree with this file or the guard would differ between production and its tests.
         */
        public static final int DEFAULT_PAIR_COOLDOWN_TICKS = 20;

        /** Documented default of {@link #areaChargeReceiveCapPerSecond}; see the note above. */
        public static final double DEFAULT_RECEIVE_CAP_PER_SECOND = 6.0;

        /** {@code ALL_PLAYERS} / {@code SAME_TEAM_ONLY}; never {@code isAlliedTo()} alone. */
        public final ModConfigSpec.ConfigValue<String> allyMode;

        /** Internal cooldown for one caster charging one receiver. */
        public final ModConfigSpec.IntValue areaChargePairCooldownTicks;

        /** Ceiling on what one receiver can gain from {@code area_charge} per second. */
        public final ModConfigSpec.DoubleValue areaChargeReceiveCapPerSecond;

        private MultiplayerOptions(ModConfigSpec.Builder builder) {
            builder.push("multiplayer");
            allyMode = builder
                    .comment(" 友方判定：ALL_PLAYERS / SAME_TEAM_ONLY（无计分板队伍时 isAlliedTo 会给 false，故不用它做唯一判据）")
                    .define("allyMode", "ALL_PLAYERS", inList(ALLY_MODES));
            areaChargePairCooldownTicks = builder
                    .comment(" 同一施放者 → 同一接收者的 area_charge 内部 CD（tick）")
                    .defineInRange("areaChargePairCooldownTicks", DEFAULT_PAIR_COOLDOWN_TICKS, 0, 72_000);
            areaChargeReceiveCapPerSecond = builder
                    .comment(" 每个接收者每秒从 area_charge 获得的上限")
                    .defineInRange("areaChargeReceiveCapPerSecond", DEFAULT_RECEIVE_CAP_PER_SECOND, 0.0, 100.0);
            builder.pop();
        }
    }

    /**
     * {@code [world]} section: Guildhouse per-player islands, Clan Battle battlefield, stationary
     * teleport warmup, built-in protection, FTB Chunks auto-claim, and multiplayer sleep refresh.
     */
    public static final class WorldOptions {

        public final ModConfigSpec.BooleanValue enableGuildhouse;
        public final ModConfigSpec.BooleanValue enableClanBattle;
        public final ModConfigSpec.IntValue teleportWarmupTicks;
        public final ModConfigSpec.BooleanValue guildhouseProtection;
        public final ModConfigSpec.BooleanValue autoClaimFtbChunks;
        public final ModConfigSpec.BooleanValue singlePlayerSleepRefresh;

        private WorldOptions(ModConfigSpec.Builder builder) {
            builder.push("world");
            enableGuildhouse = builder
                    .comment(" 启用公会之家维度：新玩家出生在独立浮空岛、发放归乡石并启用传送碑")
                    .define("enableGuildhouse", true);
            enableClanBattle = builder
                    .comment(" 启用独立公会战战场维度与 Boss 祭坛")
                    .define("enableClanBattle", true);
            teleportWarmupTicks = builder
                    .comment(" 维度传送与归乡石的原地静止咏唱时长（tick，60 = 3 秒；0 = 立即传送）")
                    .defineInRange("teleportWarmupTicks", 60, 0, 600);
            guildhouseProtection = builder
                    .comment(" 公会之家内置领地保护：防爆、防怪物破坏，且仅岛主与持同岛归乡石者可建造与开箱")
                    .define("guildhouseProtection", true);
            autoClaimFtbChunks = builder
                    .comment(" 检测到服务器安装 FTB Chunks 时，自动替玩家认领公会之家岛屿区块")
                    .define("autoClaimFtbChunks", true);
            singlePlayerSleepRefresh = builder
                    .comment(" 多人联机友好睡眠：默认将睡眠比例设为 1%，并在公会之家入睡时同步推进主世界天数以刷新每日好感")
                    .define("singlePlayerSleepRefresh", true);
            builder.pop();
        }
    }

    /**
     * {@code [weapon]} section: signature weapon protection toggles against external mod curio
     * confiscation (anti-strip) and curio suppression/silence effects (anti-silence).
     */
    public static final class WeaponOptions {

        /** Prevent external mods/bosses from forcibly unequipping or confiscating the signature weapon. */
        public final ModConfigSpec.BooleanValue antiStrip;

        /** Prevent external curio-silence/suppression effects from disabling signature weapon resonance & stats. */
        public final ModConfigSpec.BooleanValue antiSilence;

        private WeaponOptions(ModConfigSpec.Builder builder) {
            builder.push("weapon");
            antiStrip = builder
                    .comment(" 专武防剥离：开启后，防止外部模组或 Boss（如亚波伦）在战斗中强制没收/脱下饰品栏中的角色专武；手动打开饰品界面仍可自由更换")
                    .define("antiStrip", true);
            antiSilence = builder
                    .comment(" 专武防屏蔽：开启后，抵御外部模组的饰品沉默/封印效果（如七宗罪等），确保已装备专武的属性加成、技能/UB 共鸣与主动技正常生效")
                    .define("antiSilence", true);
            builder.pop();
        }
    }

    /**
     * {@return a validator accepting only the given strings}
     *
     * <p>Not {@code Builder#defineInList}, which is the obvious spelling but crashes world start:
     * when the TOML file does not exist yet, {@code ModConfigSpec.correct} probes every option with
     * {@code test(null)}, and {@code defineInList} delegates to {@code acceptableValues::contains}
     * — while {@code List.of(...)} answers {@code contains(null)} with a
     * {@code NullPointerException} instead of {@code false}. The resulting failure is a fatal
     * {@code Exception in server tick loop} during {@code ConfigTracker.createDefaultConfig}, i.e.
     * before the config file is ever written.
     *
     * <p>The {@code instanceof} pattern admits {@code null} and answers {@code false}, which is what
     * the spec's "unknown value falls back" rule wants anyway.
     *
     * @param accepted the permitted strings
     */
    private static Predicate<Object> inList(List<String> accepted) {
        return value -> value instanceof String text && accepted.contains(text);
    }
}
