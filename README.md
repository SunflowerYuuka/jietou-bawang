# 接头霸王（Astrum）

![接头霸王项目横幅](docs/images/banner.png)

接头霸王（Astrum）是 Minecraft 1.21.1（NeoForge）上的《公主连结！Re:Dive》非官方同人模组，模组 ID 为 `astrum`。收集 22 名角色、在兰德索尔角色册中编成最多 5 人小队、通过料理培养羁绊解锁六星蜕变与永恒不朽的角色专属武器、释放 3D 日系光效必杀技（UB），并探索专属个人公会之家与自愈公会战演武场。

**English summary:** Astrum is an unofficial *Princess Connect! Re:Dive*-inspired mod for Minecraft 1.21.1 on NeoForge (`mod_id: astrum`). Features 22 characters, a 5-slot Landsol Character Book, dish-based affection & 6★ awakenings, 3D anime Union Burst VFX, 22 indestructible Curios-compatible signature weapons with configurable anti-strip & anti-silence guards, personal Guildhouse islands, a self-healing Clan Battle arena, 100% original built-in art, and full datapack/resource-pack extensibility.

## 安装与联动

| 项目 | 版本与说明 |
|---|---|
| Minecraft | Java 版 1.21.1 |
| Java | Java 21 |
| NeoForge | 最低要求 `21.1.49+`（基于 `21.1.265` 构建测试） |
| 运行环境 | 客户端与服务端双端均需安装 |
| 必需前置 | **无**（本体可独立运行） |
| 可选联动 | **Curios API**（角色专武专属槽位、死亡保留、防剥离与防饰品沉默）、**FTB Chunks**（公会之家自动领地与防爆保护）、**JEI** |

将 `astrum-0.1.0.jar` 放入游戏实例的 `mods/` 目录即可。

## 核心玩法

1. **收集角色与编队**：使用纸、金粒、青金石合成角色卡，右键收入角色册；多余角色卡可拆解为「记忆结晶」。打开 **兰德索尔角色册**，可在 5 个页签间一站式完成 **主页总览、角色编队、投喂料理、技能详情、专属武器锻造**。
2. **料理好感与六星觉醒**：在角色册「投喂料理」页签向指定角色赠送料理（每角色每日 1 次，不同料理共享 CD，入睡刷新），逐步解锁技能 `+` 强化、**六星必杀技**与满好感专武资格。支持通过 `#astrum:affection_dishes_1/2/3` 物品标签接入其他模组料理。
3. **3D 光效必杀技（UB）**：战斗中攻击与受击积累充能，满能后按 `V` 释放 3D 日系通透光效必杀技（不同角色拥有专属光效编排，均支持鼠标侧键绑定）。
4. **22 把永恒不朽角色专属武器**：角色满好感后在角色册「专属武器」页签一键锻造。无耐久限制、掉落物免疫岩浆/火焰/爆炸/仙人掌/闪电/超时消失/虚空吞噬；装备对应角色专武且角色在队时，激活独立于六星之外的技能与 UB 共鸣强化，法杖与弓类专武还可按 `X` 释放主动技。配合 **Curios API** 默认启用防外力剥离与防饰品沉默保护（可在 `astrum-server.toml` 或 `K` 键设置中开关）。
5. **独立公会之家与自愈公会战场地**：手持「归乡石」前往专属浮空岛公会之家（可与绿宝石合成复制给好友合住）；在 73×73 结界保护的公会战演武场中挑战 Boss，战斗结束后自动执行一次地形自愈。

### 默认按键（均支持重绑与鼠标侧键）

| 默认按键 | 作用 |
|---|---|
| 点按 `V` / 长按 `V`+`1~5` | 施放预设角色必杀 / 直接施放指定槽位必杀 |
| 长按 `B`+`1~5` | 打开 UB 预设轮盘，切换默认施放槽位 |
| `X` | 触发已装备角色专属武器的主动技能 |
| `K` | 打开模组配置界面 |

## 原创内置贴图与资源包

- **开箱即玩**：本体 JAR 内置 **全套 100% 原创自绘贴图**（头像、立绘、角色卡、技能图标、状态图标、专武、UI 边框与 UB 粒子），不装任何资源包即可获得完整视觉体验。
- **支持资源包覆写**：如需使用自制或第三方材质包，将资源包 ZIP 放入 `resourcepacks/` 启用即可按同路径无缝覆写（支持 `F3+T` 热重载）。本地脚本见 [tools/](tools/)。

## 数据包与附属扩展

- **自定义角色**：在数据包内创建 `data/<命名空间>/astrum/character/<角色名>.json`（参考 [djeeta.json](src/main/resources/data/astrum/astrum/character/djeeta.json)）。
- **自定义专武**：在数据包内创建 `data/<命名空间>/astrum/weapon/<角色名>.json`。
- **附属模组 API**：`com.astrum.pcrd.api.v1` 提供 `AstrumApi`、`AstrumCombatApi`、`UbChargeEvent`、`UbActivatedEvent` 等公开接口，便于附属模组（如饰品扩展、Boss 扩展）零耦合接入。

## 从源码构建

在项目根目录使用 JDK 21 执行：

```powershell
.\gradlew.bat build
```

产物位于 `build/libs/astrum-0.1.0.jar`，仅运行单元测试可执行 `.\gradlew.bat test`。

## 鸣谢与授权

本项目为非商业同人作品，未经 Cygames 或 Mojang Studios 授权或认可。源代码与仓库内原创贴图采用 [MIT 许可证](LICENSE)；详细素材声明见 [NOTICE.md](NOTICE.md)。
