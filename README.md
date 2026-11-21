# 接头霸王（Astrum）

![接头霸王项目横幅](docs/images/banner.png)

接头霸王是 Minecraft 1.21.1 的《公主连结！Re:Dive》非官方同人模组，模组 ID 为 `astrum`。你可以收集 22 名角色的角色卡，从中选出最多五人编队。队伍中的角色提供战斗技能；积满充能后，可以施放指定角色的必杀技（Union Burst，简称 UB）。

**English summary:** Astrum is an unofficial Princess Connect! Re:Dive mod for Minecraft 1.21.1 on NeoForge. Collect character cards, assemble a party of up to five, and use their skills and Union Bursts in combat. The mod includes 22 characters and supports additional character definitions through data packs.

## 安装

| 项目 | 版本与说明 |
|---|---|
| Minecraft | Java 版 1.21.1 |
| Java | 推荐使用 Java 21，也是项目的编译目标 |
| NeoForge | 项目使用 21.1.265 构建；模组声明的最低版本为 21.1.49 |
| GeckoLib | 必需，未内置。推荐使用适用于 **Minecraft 1.21.1、NeoForge** 的 4.9.3 版 |

从 [Modrinth](https://modrinth.com/mod/geckolib) 或 [CurseForge](https://www.curseforge.com/minecraft/mc-mods/geckolib) 下载对应的 GeckoLib，将它和本模组的 JAR 放入同一游戏实例的 `mods/` 目录。多人游戏的客户端和服务端都需要安装这两个模组。

## 从第一张卡到第一次必杀

1. **获得角色。** 将纸、金粒和青金石各一份无序合成角色卡。查看卡上的角色名，手持卡片右键即可将该角色收入角色册。对已拥有的角色再次使用卡片不会消耗它；多余的卡可以单独放入合成栏制成「记忆结晶」。
2. **编入队伍。** 用一本书、两张纸和一根线合成角色册，手持右键打开。在编队区选择已获得的角色，再选择队伍槽位。也可以用命令编队，例如将已获得的姬塔放入一号位：`/astrum party set 1 astrum:djeeta`。
3. **施放必杀。** 在战斗中积攒充能。按住 `B`，再按 `1` 至 `5`，选定要使用的队伍槽位；充能满足条件后，点按 `V` 施放该角色的必杀。轮盘只切换槽位，不能把角色加入队伍。若提示槽位为空，请先打开角色册编队。
4. **培养角色。** 击杀敌人可为参战角色积累经验。用一个碗和两份小麦合成「米饭」，手持料理使用可提升好感。不同角色的技能及其好感加成以角色数据为准。例如，姬塔的基础必杀是「疾风剑雨」，达到第三阶好感后改为「星河漫天」。

### 默认按键

| 操作 | 作用 |
|---|---|
| 点按 `V` | 施放当前选定角色的必杀 |
| 按住 `V`，再按 `1` 至 `5` | 直接施放对应槽位角色的必杀 |
| 按住 `B`，再按 `1` 至 `5` | 切换默认槽位，不施放必杀 |
| `K` | 打开模组设置 |

可在「选项 → 控制」中修改按键。必杀的屏幕特效由客户端显示；在客户端配置中将 `[effect]` 下的 `enableUbCastEffect` 设为 `false` 可关闭该特效，不影响服务端的战斗结算。

## 素材准备

角色头像、立绘和技能图标等使用独立的美术资源。已有配套资源包 `astrum-assets.zip` 的玩家，可将 ZIP 原样放入游戏实例的 `resourcepacks/` 目录，再在「选项 → 资源包」中启用。资源包只提供美术文件，不能代替模组或 GeckoLib。缺少相应贴图时，角色册等界面会显示占位图。

如需自行打包，请先准备有权使用的本地素材，并按 [素材工具目录](tools/) 中相应生成脚本的要求设置输入路径。在项目根目录运行：

```powershell
python tools/build_asset_pack.py
```

默认输出为 `build/astrum-art.zip`。资源包按素材类型分开打包（`astrum-art.zip` 图标与立绘、`astrum-audio.zip` 音频、`astrum-models.zip` 实体建模），只生成有内容的那些——目前只有美术包。已有生成好的贴图时，可使用 `--skip-generators` 跳过生成步骤。打包选项见[资源包脚本](tools/build_asset_pack.py)。

当前**没有任何实体动画**。依赖里的 GeckoLib 只服务一个尚未启用的占位演出实体，资源中也只有姬塔一套模型与动作；更根本的原因是原作没有可复用的 3D 模型或骨骼数据，卡面是无法驱动骨骼的 2D 立绘，所以逐角色动画需要自行建模。游戏内现在的演出是 2D 的：必杀切入图与粒子。

## 用数据包添加角色

在数据包内创建 `data/<命名空间>/astrum/character/<角色名>.json`。例如，`data/example/astrum/character/iris.json` 对应的角色 ID 为 `example:iris`。添加新角色请使用自己的命名空间，以免与现有角色使用相同的 ID。

可从[姬塔的角色定义](src/main/resources/data/astrum/astrum/character/djeeta.json)入手：`displayName` 指定显示名称，`effects` 定义技能的触发条件和效果，`ub.base` 与 `ub.enhanced` 分别定义基础和强化必杀，`growth` 与 `affection` 描述升级和好感成长。数据包可以组合模组已有的触发条件和效果；各角色的实现可对照[角色效果表](docs/character-effect-mapping.md)。

## 从源码构建

在包含 Gradle Wrapper 的项目根目录打开 PowerShell，使用 JDK 21 执行：

```powershell
.\gradlew.bat build
```

当前版本的模组产物为 `build/libs/astrum-0.1.0.jar`。只运行单元测试时使用 `.\gradlew.bat test`。首次构建需要下载依赖，包括来自 `dl.cloudsmith.io` 的 GeckoLib。如需代理，请在个人 Gradle 配置中设置；项目没有预设本机代理。游戏内的检查项目见[验收清单](docs/acceptance-checklist.md)。

## 鸣谢与授权

原作及角色美术来自 [Cygames《公主连结！Re:Dive》](https://priconne-redive.jp/)。素材整理参考[干炸里脊资源站](https://redive.estertion.win/)，数值参考 [RediveData](https://github.com/KiruyaMomochi/RediveData) 和[萌娘百科](https://zh.moegirl.org.cn/)。项目使用 [NeoForge](https://neoforged.net/)、[ModDevGradle](https://github.com/neoforged/ModDevGradle) 和 [GeckoLib](https://github.com/bernie-g/geckolib)，并使用 [DeepSeek](https://www.deepseek.com/) 辅助开发。项目横幅与部分必杀特效由 [OpenAI](https://openai.com/) 工具生成；角色立绘、头像及取自原作的粒子素材不属于这一类。

本项目为非商业同人作品，未经 Cygames 或 Mojang Studios 授权或认可。源代码采用 [MIT 许可证](LICENSE)，该许可证不覆盖原作角色、美术或其他第三方素材。素材来源、使用范围及权利人联系方式见[版权与素材声明](NOTICE.md)。
