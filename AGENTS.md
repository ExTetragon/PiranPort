# PiranPort 项目指引

> 状态快照：2026-12-06。供后续开发者和编码代理读取；行为变更后应同步更新本文与 `../docs/开发日志.md`。

## 1. 工作范围与文档约定

- **策划书保持原样**。`../docs/策划书.pdf` 是原始设计资料，保持原样，不追加实施校正、不重新排版或重建。只有用户明确要求修改它时才改变此约定。
- 开发历史、与原设计的差异、实施校正及验收不通过项按第 10 节规范写入 `../docs/开发日志.md`，不记录通过结果、待验收项或文档编辑过程。当前PDF为用户更新后的12页、864263字节，SHA-256：`42239fe3d46146684a2bb02ff8644f003ada1ecc2b7811814f160f8675e65c8d`；弹药物品实现期间未修改。
- 具体规则参考 `../docs/designs/3.1-矿物资源-实现方案.md`；逐项问题见 `../docs/guides/3.1-矿物资源-修复说明.md`；人工验收和历史自动用例见 `../docs/guides/3.1-矿物资源-测试清单.md`。
- 蓝图模块规则与 BP01–BP18 验收范围见 `../docs/designs/3.2.1-蓝图-实现方案.md`，参数及状态见 `../docs/tables/后勤-军工.xlsx`。船坞规则与 SY01–SY20 验收范围见 `../docs/designs/3.2.2-船坞-实现方案.md`；开发工厂已实现，规则与DF01–DF22见`../docs/designs/3.2.3-开发工厂-实现方案.md`，23项费用／产量见军工表；八弹种物品及逐弹种点数已实现，规则与AM01–AM05见`../docs/designs/3.2.4-弹药物品-实现方案.md`；弹药生产线、八项配方及铜粒已实现，规则与AL01–AL25范围见`../docs/designs/3.2.4-弹药生产线-实现方案.md`，参数见军工表新增两页。
- 舰装核心规则、接口与 RC01–RC24 验收范围见 `../docs/designs/2.1.1-舰装核心-实现方案.md`，参数及状态见 `../docs/tables/舰装-舰装核心.xlsx`；玩家舰装栏数据挂载、四边界生命周期、分级同步与 RS01–RS18 验收范围已于 `0.2.0` 实现，规则见 `../docs/designs/2.1.2-舰装栏与数据挂载-实现方案.md`；完整核心版舰装界面 GUI（`364×228` 本体 + 顶部框外双页签、虚拟核心槽、换核确认门禁、横向带刻度燃油条与 `RG01–RG24` 验收范围）已于 `0.2.1` 实现并通过实机验收，规则见 `../docs/designs/2.1.2-舰装界面-实现方案.md`，视觉源见 `../docs/gui/舰装界面-风格源.svg`；舰娘状态与变身系统（`Alt+G` 变身与 `R` 射控快捷键、双向 10s 冷却、牛奶净化负面效果、血量/护甲瞬态加成与截断、核心锁与外部失效兜底、4s 热换装预热、三船型三档余数耗油与双端同源水面巡航/冲刺物理、20 tick 舰载机自动补油、油尽/易燃效果、轻量状态 HUD、五分组公共配置与 `TS01–TS24` 验收范围）已于 `0.2.2` 实现并通过实机验收，规则见 `../docs/designs/2.1.3-舰娘状态与变身-实现方案.md`；舰装渲染与模型架构及第一人称/扩展骨架强化已于 `0.2.3`/`0.2.4` 实现，规则分别见 `../docs/designs/2.1.3.3-舰装渲染与模型架构-实现方案.md` 与 `../docs/designs/2.1.3.3b-舰装渲染骨架强化与扩展契约-实现方案.md`；火炮与深弹战斗系统（5 型主炮 + 1 型深弹投射器 + 1 型设备栏自动近防副炮、核心弹药库扣弹与单炮座逻辑弹 + `#minecraft:bypasses_cooldown`、射控左键连发/数字键 `1–6` 与滚轮选槽/`Shift+左键` 自由直瞄/`C` 切弹/`B` 切齐射与轮射与单射/鼠标中键火控锁定、双端同源低伸抛物线解算与物理角散布收敛、`[combat]` 配置与 3D 投影战斗 HUD/Hitmarker 及 `CB01–CB17` 范围）已于 `0.2.5` 实现并于 `0.2.7` 完成 P0 缺陷修复与 P1 射控投影体验优化，规则见 `../docs/designs/2.2.1-火炮与深弹战斗-实现方案.md`；深海测试标靶与原型深海重巡（纯 `PathfinderMob` 水面底座、非 `Enemy` 四档预设靶船与 3s 齐射/30s HE-AP 分摊统计、可合成标靶浮标与跨维度配额/持久化撤销、300 HP/20 护甲/4 韧性主动敌对深海重巡、双侧炮口 12 tick 前兆与硬编码永不破块红光敌弹、PVP/PVE 伤害倍率隔离、`[abyssal]` 公共配置、官方 MC 原版增强 Slim 同构人形骨架+核心骨热替换契约与 `AB01–AB18` 范围）已于 `0.2.6` 实现，规则见 `../docs/designs/2.2.5-深海测试标靶与原型深海舰-实现方案.md`；装备生存闭环、开发工厂维修页与共享底部舰仓桥（护甲方案 A 与可被 AP 穿透且封顶 50% 抗冲击层、快修自动受击/低血连续续吃与手动瞬时双轨、损管免死与 10s 不可净化抢修带/10 tick 短保护、6 型被动设备叠加/递减曲线与耐久损耗、纯领域舰种适配向下兼容与超重软惩罚、`RiggingScreen` 四色冷却读条、开发工厂「装备维修」页签 6+4 在装镜像勾选 + 3×4 瞬态手动槽与修后重预热装弹、`ShipCargoMenuBridge` 底部「物品栏｜舰仓」与同风格可拖拽滑块、协议 `"7"` 及 `ES01–ES20` 范围）已于 `0.2.8` 实现，规则见 `../docs/designs/2.3-装备生存闭环-实现方案.md`；雷达超视距与声呐水下感知呈现、射控右键固定档放大与全设施共享舰仓桥（BVR 贴边方位箭头与精确米数、`SensorContactTracker` 防加载区块 DDA 扫描与 `1+4` 穿水不穿墙 LOS/同 tick 去重磨损/被发现与被锁定告警、客户端 `[perception]` 5 项显示开关与有封顶水雾放宽、友方共享 `SensorContactVisibilityPolicy.SELF_ONLY` 接口、零 Mixin 射控右键 `1.5×–4.5×` 平滑放大/三次方灵敏度与光学测距、船坞与弹药生产线共享「物品栏｜舰仓」切换及 `CommitSeq` 原子开工、协议 `PlayerRiggingNetworking` `"8"` / `ManufacturingNetworking` `"2"` / `AmmunitionFactoryNetworking` `"2"` 与 `SP01–SP20` 范围）已于 `0.2.9` 实现并通过实机验收，规则见 `../docs/designs/2.4-感知呈现与全设施舰仓-实现方案.md`；鱼雷作战、进水纯减速状态、潜艇六向潜航/独立潜航值/水下隐匿反潜及水下演习标靶预设（六联 610mm 3 枚极窄扇与 G7eT10 单发及水面舰机制分化、空抛入水与陆地哑弹、直航遇水面转 `0.45` 格平航、双轨声自导 `5°/tick`+`120°` 上限+`0.9` 格水下近炸、50% 护甲与抗冲击穿透、`piranport:flooding` 纯减速及五维消除衰减、可全改绑六向潜航/默认 `120s` 潜航值/水下隐匿 `0.3×` 发现距与 `4s` 开火破隐、第 5/6 档 4 格潜靶与协议 `"9"`、`TP01–TP20` 范围）已于 `0.2.10` 实现并通过实机验收，规则见 `../docs/designs/2.2.2-鱼雷与潜艇作战-实现方案.md`；海空一体化第一轮导弹作战、公共空域与统一软惩罚（`SY-1`/`MK-10` 发射与连续包络净空、全武器统一 `1.35×` 装填与 `1.50×` 散布软惩罚、`NavalMissileEntity` 原子 `terminateOnce` 防双爆、MAWS 与 `MK-10` 默认关闭自动反导运动学拦截、`AerialTargetDummyEntity` 对空靶机、显式失败提示区分与海空靶潜行左右键直接回收、火焰 DOT 快修抑制、`PlayerRiggingNetworking`/`RiggingMenuNetworking` `"10"` 与 `MS01–MS20` 范围）已于 `0.2.11` 实现并通过实机验收，规则见 `../docs/designs/2.2.3a-导弹与公共空域-实现方案.md`；海空一体化第二轮舰载机体系、彩云有限中继、原型深海轻母、演习靶场信标方块化重构与终极 5 键 + 零 Mixin `Tab` 战术轮盘（4 型舰载机与定翼机有限转弯/机翼滚转/客户端平滑插值/四段式攻脱离回环、`16/12/9/4.5` 格四档平飞高度、`C6N` 72 格定点与 `RECON_RELAY` 中继赋能飞机与 `SY-1`、单切面幂等出击清算与在空锁槽、`AbyssalLightCarrierEntity` 原型深海轻母、自动快修纯血量阈值轮询、`TargetBeaconBlock` 演习靶场信标方块/海军蓝配置 GUI/青蓝光柱/靶体发光及开放空靶手动计伤、终极 5 键 `G`/`R`(短按射控+长按 0.8s 变身解除)/`Tab`(叠层战术轮盘含 `HE/AP/AA` 与双轨副炮开关)/`中键`/`Left Shift`(可改绑下潜)、`Alt+左键` 统一组合、HUD 高清武器图标槽与协议 `"11"`、`AR01–AR19` 范围）已于 `0.2.12` 实现并通过实机验收，规则见 `../docs/designs/2.2.3b-舰载机与深海轻母-实现方案.md`；熟练度增长及其他模块仍未实现。
- 武器、设备和飞机的初步设计见 `../docs/designs/2.2-装备-初步开发方案.md` 与 `../docs/tables/舰装-装备.xlsx`：15类注册、21个耐久型号及2种普通消耗品，全部条目列入创造栏；耐久装备不可堆叠并保存装备耐久，飞机另存燃油；快修／损管堆叠64／16，导弹和雷达取消目标域细分，防空炮类别改为副炮，首批以原作素材改造为32×32贴图。物品层、开发工厂23项配方与维修、6型被动设备数值与损耗、快修/损管自动及手动生存闭环已于 `0.2.8` 实现（附加装甲初版耐久 `600/1200/1800`，动力 `1800`，飞机容量 `2000 mB`）。
- `../docs/tables/后勤-矿物.xlsx` 为矿物参数及实现说明，包含物品、方块、流体三表；`../docs/tables/舰R食物.xlsx` 同时保留食物设计与实现状态。实现状态不能代替或覆盖未实现的设计效果。修改表格时保留样式、筛选、冻结窗格及无关单元格。
- 快修／损管普通消耗品规则已于 `0.2.8` 完整接入：无耐久、型号组件及属性修正，保留独立注册ID和设备标签；物品与设备栏堆叠分别64／16，开发一次1张图纸产8个快修或1个损管；`[equipment]` 配置提供 `allowAutoQuickRepairFromInventoryAndCargo`（默认 `true`）、`allowManualQuickRepair`（默认 `false`）、`quickRepairCooldownTicks`（默认 `40`）、`allowDamageControlFromPlayerInventory`（`0.2.13` 起默认 `true`）与 `allowDamageControlWhenUntransformed`（默认 `false`），详细规则见[装备生存闭环方案](../docs/designs/2.3-装备生存闭环-实现方案.md)。
- 参考模组源码、素材与拆解分析统一保存在仓库外的 `../../mc-refs/` 目录，不纳入模组构建；通用美术参考保存在同级 `art-refs`，文档美术目录内的 `references/README.md` 与 `sources.json` 只记录来源索引。格雷科技花纹参考统一使用 `GregTechCEu/GregTech-Modern`，不另建或混用其他格雷科技版本目录。
- **目录与 Git 边界**：项目文档统一放在上层 `../docs/`；参考模组按项目归入 `../../mc-refs/`。JUnit 5 / ArchUnit 单元测试（`test/`）、GameTest（`gameTest/`）、工具及验收 Gradle 脚本统一外置在 `../dev/1.21.1-neoforge/`，三者不在当前 Git 跟踪树内。默认 `build` 不加载本地测试与测试依赖；显式加 `-PwithLocalTests=true` 才加载外置 `test`/`gameTest` 源集和验收任务，`-PlocalTestRoot=...` 可指定路径。不要把外置内容复制回项目上传。
- 项目已有大量暂存的功能变更和额外工作区修改。先检查 `git status` 与差异，保留已有工作；不要通过 reset/checkout/clean 批量消除修改，不自动提交或发布。
- 不因文档整理或静态检查启动玩家存档、停止用户的 IDE/游戏，或改写无关环境配置。
- **内部测试存档政策**：当前不维护旧版本存档、旧字段或旧结构迁移，不为功能更改增加向后兼容分支或专用迁移测试。测试使用新存档；不自行删除未明确范围的玩家存档。配置降容守恒、数据包／标签变化、异常数据拒绝、网络校验和跨模组接口属于当前有效行为，继续维护。
- **GUI 默认风格**：优先采用[GUI 风格规范](../docs/gui/GUI-风格规范.md)，以[船坞定稿](../docs/gui/船坞-GUI-定稿.png)和[开发工厂定稿](../docs/gui/开发工厂-GUI-定稿.png)为基线：深海军蓝软渐变、大尺度低对比菱形、窗口内沿局部技术线纹；标题采用开发工厂蓝色斜切带，边框花纹采用船坞格式。窗口之外仅显示游戏世界。默认字体、融合图标标签、约63.435°控件斜边；布局及交互坐标按页面保留。
- **全模组统一美术规范**：全模组世界氛围协调、宏观建筑与聚落、九大母港设施、战术浮标、单体建材方块与 2D 物品统一遵循[全模组统一美术规范](../docs/art/全模组统一美术规范.md)（v3.4 五级自顶向下美术金字塔 + 建筑六步法 + 模型五步法 + 同模块统一标准 + 零前置原生连接材质 CTM 规范，2026-12-05 定稿；**角色皮肤与深海敌舰保留专题留口**）：以「神似舰R而不照搬、转译为 MC 原生体素」为总纲（四层舰R对齐刻度 + 五阶饱和度/视觉频率梯度 + 统一尺度标尺 + 零原图直抄入 JAR 版权红线），由 `M5` 世界氛围（暗穹檐口 `L≥82` + 照明即 IFF）→ `M4` 宏观建筑（五大谱系形态语法卡、远/中/近三距构图、`60/30/10`、建筑-设施跨谱系共生、双态退化文法及「概念图 → 参数构件库 `.nbt`/Axiom 精修 → 无头渲染自检」六步闭环）→ `M3` 九大母港设施 1:1 重制（`16 px/格` 主尺度〔细部 `≤32 px/格`〕、`admiralty` 首批 `1×2` 试点、Blockbench 素体分件正交白模四道护栏与三建筑背景验视）与四浮标 → `M2` 单体方块（由 `M4 60/30/10` 面积角色反推单块低/中/高频工艺、同一模块纹理统一五维标准、零前置客户端 `BakedModelWrapper+ModelData` 四级 CTM〔`CTM-1` 柱连 / `CTM-2` 紧凑 `64×32` 四象限 47 连通 / `CTM-3` `2×2` 大纹理，矿物存储块本体维持 `CTM-0` 并对外部 CTM 友好适配〕、单一血缘金属色阶，皮兰与深海人文独立家族各 `18–22` 块/上限 `25` 随 `1.1 M6/M8` 分期注册）→ `M1` 2D 物品（非舰R源强制 `16×16`，舰R源 `16×16` 优先按需升 `32×32`，同组同格且三货币锁 `16×16`）；全仓零历史豁免，校验执行三阶实机验收与 `art_lint` 双轨分级（含孤立 1px 噪点计数与 CTM 切片校验），生产工作流见[AI工具-贴图与建模-调研清单](../docs/guides/AI工具-贴图与建模-调研清单.md)（第 11–13 节），修整落地见[4.5 现网资产统一修整方案](../docs/designs/4.5-现网资产与建筑风格统一修整-实现方案.md)（v1.7）。

## 2. 工程身份与技术栈

| 项目 | 当前值 |
|---|---|
| 名称 / Mod ID | 皮兰港 PiranPort / `piranport` |
| 包 / Maven Group | `com.lex0v0.piranport` |
| 当前版本 / jar | `0.4.5` / `piranport-0.4.5.jar` |
| Minecraft / Java | `1.21.1` / JDK 21 |
| NeoForge / GeckoLib | NeoForge `21.1.259`；GeckoLib 4 开发基线 `4.9.3`（客户端必需前置 `[4.9.0,5.0)`，不内嵌） |
| 可选联动模组 | YSM 开发基线 `2.6.5-neoforge+mc1.21.1`（`[2.6.0,3.0)`）；YSM Mapping API 开发基线 `0.1.8`（`[0.1.8,1.0)`，Modrinth 版本 ID `z2Nqq7jL`）；TLM 开发基线 `1.5.4-neoforge+mc1.21.1`（`[1.5.0,2.0)`）；主构建仅 `compileOnly`（ArchUnit `R10`/`R11` 守护 `compat.ysm` 与 `compat.tlm` 包隔离）；TLM 经 `Compat / Client (TLM)` 与 `Server (TLM)` 隔离开发态直跑，YSM 与三装联调经 `deployCompatToLauncher` 一键部署至正式启动器（路径配置于 gitignored `local.properties` 或 `-PcompatLauncherDir`） |
| Gradle / 插件 | Wrapper `9.2.1` / ModDevGradle `2.0.148` |
| Parchment | Minecraft `1.21.1`，映射 `2024.11.17` |
| 许可证 | GPL-3.0 |

`neoforge.mods.toml` 依赖下限为 `[21.1.148,)`（规避 `<= 21.1.147` 上游 `ComponentItemHandler#extractItem` 越界抽取复制缺陷，基线兼容 `21.1.150–21.1.259+`）。版本配置集中在 `gradle.properties`，构建逻辑在 `build.gradle`。

这是**单个 Gradle 模组**。IDE 中的 `PiranPort`、`PiranPort.main`、`PiranPort.test`、`PiranPort.gameTest` 是项目/源集视图，不是四个可独立发布的模组。`test`（零游戏启动 JUnit 5 + ArchUnit 静态架构守护）与 `gameTest` 均外置在 `../dev/1.21.1-neoforge/`（均不进入发行包），外置边界见第 7 节。

## 3. 已实现内容与边界

- 共157个注册物品：48 个舰R官方餐厅食物物品（46 道官方菜谱 + 2 道官方联动彩蛋，全部可食用）、14 个 3.1 矿物资源物品、2 个蓝图物品、1 个舰装核心物品、8 个弹药物品、1 个船坞物品、1 个开发工厂物品、1个弹药生产线物品、1个铜粒、15个装备类别物品（21耐久型号及2消耗品）、1个演习靶场信标方块物品、33个深海遗迹与前哨站建筑方块物品、1个双维陆海两栖归航浮标方块物品（`homing_buoy`）、1个海域战役指挥浮标方块物品（`campaign_command_buoy`）、1个决战主岛中枢信标方块物品（`decisive_command_beacon`）、5个港区设施锚点方块物品（提督府、港区商店、港区餐厅、夕张工程局、港区学院）、13个探索/初始/掉落/科技/港区/战役/决战物品（门框残片、战利品、纯手持雷达海图、深海信标核、无序意志碎片、深渊罗经、深海战报档案、初始舰礼包、舾装图纸、提督终端、战备券、跨维中继核心、功勋）及10枚深海刷怪蛋（含重巡、轻母、补给舰、驱逐舰、轻巡洋舰、战列巡洋舰、潜艇、战列舰、正规航母与要塞固定炮台，演习标靶刷怪蛋已移除）；测试夹具不属于发行注册项。
- 全部 48 个舰R食物均可食用并统一列入 `piranport:feast`（`royal_naval_salted_beef` 已支持直接食用并继承 Lv.3 效果，`american_burger` 继承 Lv.3 效果；已移除 12 个非舰R派生项与废弃盘装咸牛肉合成配方，修正 `shrimp_tempura` 与 `bolognese_lasagna` 命名）。
- 已有基础食物值、16 道 `food_effects` 增益、部分容器/堆叠行为、创造栏、全 48 张 `32×32` 农夫乐事风原生像素图及中英文语言资源。食物表中的其余扩展特殊效果设计尚未全部实现，不以注释或表格当作运行功能。
- 矿物含矾土、铝、硝土、钢、原油/燃油及燃料桶；连同船坞、工厂、演习靶场信标、归航浮标、海域战役指挥浮标、决战主岛中枢信标、深海遗迹与前哨站 33 方块及提督府/港区商店/港区餐厅/夕张工程局/港区学院 5 方块共 51 个固体方块、1 个跨维传送门方块（`abyssal_portal`）、2 个流体方块，2 个 FluidType、4 个静止/流动 Fluid。
- 手写与生成资源合计 915 个 JSON（零重复路径）与 31 份海洋/沿海/深海基地/决战主副岛结构 `.nbt` 模板；89 份 DataGen 生成资源（`src/generated/resources`）统一覆盖全部 49 个常规固体方块掉落（指挥浮标与决战中枢信标无生存掉落）、`c:` 矿物与模组核心/装备/弹药物品标签、图纸配方、纸标签、奖励表（含补给站、前哨站进阶蓝图表与末地城显式核心打捞 GLM）、追加配置与两个进度；另含零外部前置 `MultiNoiseBiomeSource` Mixin 注入的主世界特殊深海群系 `piranport:abyssal_waters`、零 Mixin 纯数据包注册的深海意志世界 `piranport:abyssal_will` 及零 Mixin 自定义结构放置器 `piranport:configurable_spread` / `piranport:abyssal_companion`。
- 2D 物品贴图共 129 张（已全部完成 `4.5` 美术统一修整，全仓 2D 物品 `art_lint` 硬错 0、全仓软告警 0）：其中 48 张 `32×32` 舰R官方餐厅菜肴农夫乐事风原生像素图（终稿快照与溯源清单见 `../docs/art/remediation-0.4.x/foods/fd32-prod/final_48_landed/`，历史 `16×16` 与旧手绘备份同存于 `foods/`；`art_lint.py` 为 `32×32` 食物设 `≤32` 色软上限）、12 张 `64×64` 逐舰核心原生立绘像素头像 + 14 张 `32×32` 四层解耦外框/角标模板（归档见 `../docs/art/remediation-0.4.x/rigging-cores/`）、23 张 `32×32` 装备与消耗品图、8 张 `32×32` 舰R同源弹药图、3 张 `16×16` 蓝图（含舾装图纸）、9 张 `16×16` 矿物/油桶图及 12 张港区货币/探索/科技图标。其余美术任务见[美术资源清单](../docs/guides/美术资源-贴图与建模待办清单.md)与[4.5 修整方案](../docs/designs/4.5-现网资产与建筑风格统一修整-实现方案.md)。
- 蓝图包含舰船/装备两个物品、24项许可、六个有效创造栏示例、动态名称/悬浮说明、2–4 格合并、有序扩展、两类宝箱奖励、纯许可查询和两个累计收集进度。模型采用两张16×16独立蓝图图标，以原版纸张轮廓和纸面中央的舰R舵轮／炮弹图案区分两类，两种图案同为7像素高，按纸面视觉中心放置；纸边采用连续浅灰渐变，淡色网格与纸边方向一致，来源与首版见[蓝图贴图记录](../docs/art/blueprints-20261031/README.md)。
- 舰装核心提供十个身份示例、共用舰种/船型、四区存储与恢复读取、燃油能力、属性汇总、熟练度 0–200 的基础接口、Shift 详情、逐舰图标及身份无关的掉落保护。普通 `/give` 无身份核心保持未初始化；创造栏图标为列克星敦。
- 船坞提供全船型单工位、12 格缓存与 32000 mB 燃油、十舰配方、图纸预留、取消退款、混投找零、缓存保存和分面能力；GUI 已接入查询、船型与舰种联动／国籍筛选、中英文搜索、右键清除、默认模型、状态点、进度与完成音效。八弹种仅材料用途，配方和战斗另议。船坞方块与物品已接入[舰R协调配色与结构花纹模型](../docs/art/shipyard-20261031-draft/README.md)，使用中性灰坞墙和钢壳、鲜明蓝黄红强调色；蓝梁沿用开发工厂横档的细亮边、对称端部接缝与中央净漆面，横档六面的深蓝边条与接缝全部为2像素，亮边1像素，黄色横档六面装饰仅用黄铜色系，保留细亮边、大块漆面与原有竖杆凹槽，图集为128×128；碰撞和选中框贴合模型并支持四向旋转。
- 开发工厂提供单工位、12格材料与16000 mB燃油、23项配方、产量快照、图纸预留、取消退款、拆除缓存、分面能力及双页签舰R风格GUI（装备开发 + 装备维修）；装备维修页提供 6+4 在装镜像勾选、3×4 瞬态手动维修槽、按钢/铝粒与燃油原子瞬修（不干扰开发任务，在装件修后重触发预热与装弹）及底部共享「物品栏｜舰仓」切换与同风格可拖拽滑块。方块与物品已接入36元素装配台模型、独立贴图及四向轮廓碰撞。五种主炮、两类鱼雷、深弹、两类导弹、副炮及四种飞机采用最新32×32稿；23个条目在预览和列表中统一使用当前物品图标，预览居中放大。原15张舰R高清原图已移出构建目录并本地归档。
- 弹药生产线提供单工位、8格原料及8格产物、八项数据包配方、枚数转有限次数、逐次扣料、缺料／满库暂停续产、中断收尾及缓存拆除；五面输出严格产物优先，四侧可输入，无图纸、流体或动力。铜粒及9:1拆合已实现；GUI 按当前制作量实时显示总需求（制作量为 0 时按 1 批参考显示「单价」）并保留机器共享的最后关闭浏览状态。方块和物品已接入45元素压装输送模型、独立贴图和四向轮廓碰撞；与船坞、开发工厂共用[材质灰阶与协调配色](../docs/art/manufacturing-family-20261101/README.md)。
- 深海测试标靶与原型深海重巡已于 `0.2.6` 实现：演习标靶保持无人浮标靶船（非 `Enemy`、4 档预设、按实际扣血统计并复原血量、副炮严格保护），浮标部署校验通过且入场后才占用跨维度配额并扣件，远程解绑在旧靶未加载时持久化撤销，仅当前配额主人回收返还浮标；原型深海重巡采用 `1.0 × 1.95`（眼高 `1.62`、`0.02` 踏水吃水）同构 Slim 人形+背挂双联重炮（`128×128` 双区图集左上兼容标准 MC Slim 皮肤，核心骨热替换兼容高精模型包），双侧炮口 12 tick 前兆后交替发射永不破块红光敌弹，仅在 `[abyssal]` 启用时接入深海开阔水面生成，死亡/`NoAI` 或目标切换即时清除蓄力及待发弹。规则见[深海标靶与原型舰方案](../docs/designs/2.2.5-深海测试标靶与原型深海舰-实现方案.md)。
- 装备生存闭环与开发工厂维修已于 `0.2.8` 实现：护甲方案 A（附加装甲原版护甲/韧性 + 可被 AP 穿透且封顶 50% 的舰装抗冲击层）、快修自动受击/低血连续续吃与手动瞬时双轨、损管免死与 10s 不可净化抢修带/10 tick 短保护、6 型被动设备叠加/边际递减曲线与耐久损耗、纯领域舰种适配向下兼容与超重软惩罚、`RiggingScreen` 四色冷却读条、开发工厂维修页签与共享底部舰仓桥；网络协议为 `"7"`（舰装菜单维持 `"7"`）。规则见[装备生存闭环方案](../docs/designs/2.3-装备生存闭环-实现方案.md)。
- 感知呈现、射控右键放大与全设施舰仓桥已于 `0.2.9` 实现：BVR 超视距锁定贴边青金方位箭头与精确整数米距离（正前方独立文字横幅、遮挡即时切 `OCCLUDED`）、`SensorContactTracker` 10t 白名单扫描与精确区块 DDA + `1+4` 穿水不穿墙 LOS/被动接触框标/被发现与被锁定轻量告警/有封顶声呐水雾放宽、射控态双端右键拦截与 `1.5×–4.5×` 零 Mixin 平滑放大及独立光学测距、船坞与弹药生产线全面接入共享底部「物品栏｜舰仓」与滑块；三线协议独立演进为 `PlayerRiggingNetworking` `"8"`、`ManufacturingNetworking` `"2"`、`AmmunitionFactoryNetworking` `"2"`。规则见[感知呈现与全设施舰仓方案](../docs/designs/2.4-感知呈现与全设施舰仓-实现方案.md)。
- 鱼雷作战、进水状态与潜艇体系已于 `0.2.10` 实现并通过实机验收：六联 610mm（3 枚 `-1.5°/0°/+1.5°` 极窄扇）与 G7eT10（单发、水面舰无锁退化直航）接入射控与核心弹药库，支持空抛入水拉平与陆地哑弹、直航水下俯仰遇水面转 `0.45` 格平航、双轨声自导（`5°/tick` + `120°` 上限 + `0.9` 格防穿墙近炸）及 50% 护甲与抗冲击穿透（`#minecraft:bypasses_cooldown`）；新增不可牛奶净化 `piranport:flooding` 纯减速状态（默认 `12s`、`-25%` 航速、快修默认满 `6s` 后清除、损管必清、退变身 `2×`/上岸 `3×` 加速消退）；潜艇支持可全改绑六向中性浮力潜航（下潜默认 `X`、水面保留原版潜行一致、水下独占下潜键、锁姿态不切 0.6 高游泳）、持久化 `120s` 独立潜航值（预算内隐藏原版气泡栏、眼部露水 `4×` 回充）、水下隐匿 `0.3×` 发现距与 `4s` 开火破隐（「隐身失效」屏幕提示、重巡 4s 脱锁宽限）及通用声呐探测接口；深弹入水改走减速下沉与 `1.8` 格质心近炸/锁定定深起爆，生存模式无可用弹种不走装填条且单一弹种禁切弹，射控态零 Mixin 隐藏第一/第三人称手持物并取消原版快捷栏选中方框；演习标靶扩展第 5/6 档水下 4 格潜靶与 `TORPEDO` 统计，`PlayerRiggingNetworking` 升至 `"9"`。规则见[鱼雷与潜艇作战方案](../docs/designs/2.2.2-鱼雷与潜艇作战-实现方案.md)。
- 导弹与公共空域拦截已于 `0.2.11` 完成第一轮实现并通过实机验收：实装 `SY-1` 反舰与 `MK-10` 防空导弹、独立导弹 `+45°` 挂点出筒与连续线段-AABB 净空扫掠、`isWaterAt` 浸水阻断与 `submerged` 预留、独立 `missileFireMode` 与 `PendingSalvoShot` 四字段重验、显式拒发原因区分（无效水面目标/超出射程/净空受阻）、全武器统一 `1.35×` 装填/`1.50×` 散布软惩罚（撤除 4 处鱼雷超限硬阻断并更新 `TP02`）、`NavalMissileEntity` 原子 `terminateOnce` 防双爆、MAWS 与 `MK-10` 默认关闭自动反导运动学拦截、`AerialTargetDummyEntity` 对空靶机与海空靶潜行左右键直接回收、火焰 DOT 快修抑制及协议 `"10"`。规则见[导弹与公共空域方案](../docs/designs/2.2.3a-导弹与公共空域-实现方案.md)。
- 舰载机体系、原型深海轻母、演习靶场信标重构与 5 键 + `Tab` 战术轮盘已于 `0.2.12` 实现并通过实机验收：实装 `phantom_fg1` / `b25_doolittle` / `tu91` / `c6n_saiun` 四型舰载机与程序化几何 1–3 僚机渲染、定翼机有限转弯角速率/压坡度滚转/客户端平滑插值、四段式攻击脱离回环与四档平飞高度（`16/12/9/4.5` 格）、`C6N` 72 格定点与 `RECON_RELAY` 中继赋能飞机与 `SY-1`、单切面幂等出击清算与在空锁槽、`AbyssalLightCarrierEntity` 原型深海轻母、自动快修纯血量阈值轮询；将 `piranport:naval_target_buoy` 重构为「演习靶场信标」方块（支持睡莲式放水面、零玩家绑定托管唯一不落盘海/潜/空靶体、海军蓝配置 GUI、垂直青蓝光柱与靶体发光开关及开放空靶手动计伤）；全模组收口至终极 5 键（`G` 舰装、`R` 短按射控/长按 `0.8s` 变身与解除、`Tab` 叠层战术轮盘、`中键` 锁定、`Left Shift` 可改绑下潜），战斗组合统一为 `Alt+左键`，HUD 武器槽升级为高清装备图标格，协议升至 `"11"`。规则见[舰载机与深海轻母方案](../docs/designs/2.2.3b-舰载机与深海轻母-实现方案.md)。
- 形态常驻与体验减负包、全 8 项数据化架构改造、全仓包结构收口及兼容性/性能/安全加固已于 `0.2.13` 实现：
  - **体验减负包**：变身改为「截断血量存返 + 10s 整备恢复」（每 5t 一跳共 40 跳，期间禁用自动快修、实际扣血中断，残血退态守恒防刷血）；陆地脱战待机零耗油；变身态手动补油仅战斗态施加 15s 易燃；燃料桶主手空手右键直充已穿戴有效核心（客户端 `getDisplayFluid()` + `ClientRiggingCache` 预测阻断副手穿透，服务端保留流体组件）；水面浮航动态 `Attributes.STEP_HEIGHT +0.5`；退出射控 60t 火控锁定宽限；移除与轮盘重复的哨戒/反导配置项并将 `allowDamageControlFromPlayerInventory` 默认改为 `true`。详见[体验优化与机制简化待办清单](../docs/体验优化与机制简化待办清单.md)。
  - **全 8 项数据化架构改造**：舰船目录（10 JSON）、装备三表合一（21 JSON）、零 Mixin 客户端动态物品图标路由（`DynamicIdentityItemModel`，清空 14 根模型静态 `overrides`）、舰装逻辑挂点（3 JSON）、深海敌舰规格（3 JSON + 动态 `SpecId` + 目录修订号热重载属性同步 + `telegraph_ticks=0` 即时攻击）、舰种/单舰配装特许例外（`RiggingFitExceptions`）、食物 `DataMapType<Item, FoodBonusData>`（`food_effects.json`）及舰载机外观 `visuals.json`（敌我隔离 + `F3+T` 热重载），配套 `DataCatalogNetworking` 协议 `"1"`。详见[数据化架构改造方案](../docs/designs/数据化架构改造-实现方案.md)与[数据包与资源包扩展编写指南](../docs/guides/数据包与资源包扩展编写指南.md)。
  - **工程收口与高危缺陷修复**：主源码顶层收口为 9 业务/表现域 + `util`，`ModBlockLoot`/`ModItemTagsProvider` 统一接管掉落与标签 DataGen，`docs/` 归档至 `designs/`、`tables/`、`guides/`、`art/`；船坞/开发工厂/弹药生产线 `VoxelShape` 简化为 8/6/4 粗轮廓盒（315/196/90 格）消除瞄准掉帧；Mod 总线事件改由 `PiranPort`/`PiranPortClient` 显式注册并新增 ArchUnit `R8` 兼容 NeoForge `21.1.150+`；补齐目录同步编解码长度上限与截断校验、武器/飞机/深海规格业务范围校验、舰载机出击账本 `creativeFree` 按起飞支付清算与跨模式结清、`RiggingItemHandler` 实存抽取夹紧、配方 JSON/网络流解码解耦目录竞态、单人登出目录复位迁至 `ServerStoppedEvent` 及 `RiggingCoreRules.definition()` 单次快照查找、玩家炮弹统一未加载区块线段预检。
- 主世界传送门遗迹（`0.3.0`）与补给站及轻型深海三舰（`0.3.1`）已于 `0.3.1` 合并实现并完成自动化验收：
  - **传送门遗迹（`0.3.0`）**：新增 7 方块（`abyssal_portal_frame`、`cracked_abyssal_portal_frame`、`abyssal_stone_bricks` 及楼梯/台阶/墙、`abyssal_glow_stone`）与 `abyssal_portal_fragment`，铁镐采集、裂损门框精准采自身/普通采 1–2 残片无时运、门框惰性右键提示与重铸配方；新增共享 `MarineStructureHelper`（开阔水域预检、自适应海床支柱、冰洋破冰、受保护边缘战损与漂浮残骸）与 `AbyssalMarineWeatheringProcessor` 水线肌理风化；4 套 `.nbt` 模板（75% 高/低干舷水面含齐水登岸台阶 + 25% 海底沉没无空气泡）、无蓝图遗迹宝箱与 32 格 `#piranport:abyssal_spawn_forbidden` 自然刷新安全区。规则见[传送门遗迹方案](../docs/designs/4.2.1-传送门遗迹-实现方案.md)。
  - **补给站与轻型深海舰（`0.3.1`）**：新增 3 套海面泊位 `.nbt` 模板（浮台泊位 / 搁浅驳船 / 燃油转运站，无机场跑道、配齐水登岸台阶与 1–3 个预灌 `4000–8000 mB` 燃油单格 `fuel_barrel`），与传送门遗迹设 `chunk_count: 1` 防叠互斥；新增数据化 `abyssal_supply_ship`（补给酱，受击或 18 格近身绕锚 `<=48` 格切向规避，必掉 `piranport:naval_trophy` 战利品且带 100t 熔炉可燃彩蛋）、`abyssal_destroyer`、`abyssal_light_cruiser` 及 3 套独立 GeckoLib 模型贴图，按世界难度一次性刷出持久化初始驻军；补给站宝箱接入限定小中型舰与武器/设备蓝图（`piranport:blueprints/supply_station`）、`50%–100%` 随机耐久中小常规装备与预留 `piranport:sea_chart_locator`（海图定位仪）。规则见[补给站方案](../docs/designs/4.2.2-补给站-实现方案.md)与[整体规划](../docs/designs/4.2-主世界遗迹与深海探索-整体规划.md)。
  - **前哨站、沿海自动朝海定向、深海战巡与非均匀风化升级（`0.3.2`）**：新增 3 种复用军工方块（`abyssal_steel_deck`、`runway_marking_deck`、`abyssal_warning_lamp`）与中阶传送门激活组件 `abyssal_resonance_core`；新增海上（`abyssal_outpost`，`48/20`，9 点开阔深水预检）与沿海（`abyssal_coastal_outpost`，`26/10`，近岸 `#is_ocean`+沙滩扩大候选带与零强载 `±16` 格贴岸吸附及自动朝海定向，与海上版互斥 `chunk_count: 6`）双态轻量化多片拼装结构（2 套 `4×32` 跑道主片 × 塔台/机库/泊位/陆侧岗亭 8 份侧翼 `.nbt`，共 10 份模块）；升级共享 `AbyssalMarineWeatheringProcessor` 为 3D 低频斑块噪声（尺度 `4.5` 格，按建筑分级 `1.0 / 0.75 / 0.45±0.15`）及 `MarineStructureHelper` 红线保护分级动态几何缺损（边缘啃蚀、屋顶破口落屑、偶发甲板塌洞、弹着焦痕热点与成簇漂浮残骸）；新增数据化 `abyssal_battlecruiser`（`360 HP / 16 甲 / 0.13 速 / 60 格视野 / 15 伤×3 连发`）并为重巡/轻母补齐持久化 `homeAnchor`，实现按难度分级向海扇区五舰种驻军；塔台核心箱必出 `abyssal_resonance_core` 并接入全舰型/飞机蓝图（`piranport:blueprints/outpost`）、`piranport:set_aircraft_fuel` 预装 `25%–60%` 随机余油四型舰载机及低概率潜艇鱼雷/导弹（剔除 `experimental_coilgun`）。规则见[前哨站方案](../docs/designs/4.2.3-前哨站-实现方案.md)。
  - **遗迹美学重制与工程契约对齐（`0.3.4`）**：新增 23 种建材（磨制深海石/台砖及其楼梯台阶、雕纹与深海石柱、仅遗迹自掉不可合成的裂纹/藤壶/锈蚀变体、零碰撞三色甲板边灯、深海混凝土及其楼梯台阶、含水钢格栅、船壳钢板、跑道入口标线、钢甲板楼梯台阶及警示条纹块），同步降饱和提亮重绘 `abyssal_stone_bricks`（`L≈73`）与四联随机钢甲板、4 帧呼吸警示航标灯及发光石脉络，并将 `AbyssalPortalFrameBlock` 升级为 4 态自动连接（`ISOLATED/VERTICAL/HORIZONTAL/CORNER`）；全部 25 份 `.nbt` 按四级材质分工与 `<=60%` 单材上限重构，`core_citadel` 改用 `turret_mount_0..3` 原地刷炮台；风化引擎移除苔石砖并接入 `dryInteriorBox` 干室护罩、`relY<=-2` 深度递增暗海晶石、切制铜/木系分族保护；结构底座补齐四向 `anchoredOrigin` 对称、沿海 `terrain_adaptation="none"` + 动态净空 + 局部护坡、连接边保护及无状态跨区块一致战损，沉没变体接入 `archaeology/abyssal_ruin`（含可疑沙砾垫底与仅残片掉落），新增 `RA01–RA04` 验收测试。规则见[遗迹美学重制方案](../docs/designs/4.2.5-遗迹美学重制-设计方案.md)。
  - **0.3.4 实机校对修复、全项目性能优化与雷达海图混合地形重制**：完成深渊海域雾效、补给站/前哨站/深海基地建筑布局与定位、传送门遗迹多形态缺损及宝箱门框掉落等实机与专项校对修复；完成全项目性能优化（舰装菜单空闲停发、热点核心零拷贝与快照缓存、雷达声呐/世界群系/风化噪声/制造设施/客户端 HUD 与渲染批处理缓存）、架构去重（抽取 `AbstractAbyssalShipEntity`、`AbstractAbyssalCarrierEntity`、`TargetDummyDamageTracker`，上提 `ManufacturingMenu`/`ManufacturingScreen` 共享舰仓桥与拖拽守卫）及死代码清理；同步将纯手持雷达海图升级为 `128×128` 2-bit 地形格（`SeaChartNetworking` 协议 `"2"`）、`256/512/1024/2048` 四档比例尺（默认 `512`）、独立守护线程池与两阶段渐进推送、近处已加载区块真实高度图/水流快照 + 远处 `NoiseRouter.finalDensity()` 真实水面密度（4 层山体防洞穴顶盖 + 14 格深海）+ 世界晶格 `16×16` LRU 瓦片缓存（上限 2048 片），并接入独立 `16×16` 高清悬浮图标图集（`sea_chart_icons.png`，0.75× 比例、亚像素定位与 360° 平滑指针）、高对比度海陆配色及全水域海岸/河岸 1px 完整封口边线，维持版本 `0.3.4`。
  - **NPC 底座、双职业村民与港务官「艾拉」（`0.3.5`）**：建立统一四级 IFF 敌我识别契约（`FactionDisposition`/`EngagementRule`/`NavalFactionPolicy`，新增 ArchUnit `R9` 守护），升级 `SensorContactTracker` 为全 `LivingEntity` 双池配额感知（非敌零磨损），并在 `Tab` 战术轮盘接入「友伤保险」开关与射控 HUD 齐射多槽高亮，同步修复 HE 溅射误伤村民、敌方鱼雷分支顺序、第三方反水及单人 `Minecraft.doWorldLoad()` 误触 `ClientPlayerNetworkEvent.LoggingOut` 清空数据化目录缺陷；新增进服初始舰礼包四选一（`starter_ship_pack`）、三类遗迹与末地城核心打捞（`SetRandomRiggingCoreFunction` + `rigging_core_end_city` GLM）、三类战斗遗迹 `spawn_overrides` 重刷新（排除补给舰）及补给舰可选自然刷新；新增海军锅（`naval_pot`，静默占位待烹饪扩展）与港务测绘台（`harbor_drafting_table`）双工作站及港区炊事员（五大国别菜系覆盖 60 种舰R食物）/海港工匠两项数据驱动村民职业（含历史空交易表自愈）；新增港务联络台（`harbor_liaison_desk`）与派驻不落盘港务官「艾拉」（`piranport:port_ella`，32 格持久冷却与界面实时读秒）、玩家权益账本 `PLAYER_NPC_LEDGER`（死亡保留）、任意尺寸 UV 连续九宫格海军蓝窗口引擎 `NavalGuiTheme`（驱动初始舰与艾拉界面：战利品兑换 / 日常+周常双轨委托 / 零强载调查简报）及 6 类并发安全热重载 NPC 数据目录（`NpcCatalog`，`NpcNetworking` `"1"`、`PlayerRiggingNetworking` `"12"`、`DataCatalogNetworking` `"2"`）。规则见[NPC整体规划](../docs/designs/4.1-NPC体系与分级获取-整体规划.md)与[4.1.1实现方案](../docs/designs/4.1.1-NPC底座与艾拉港务体系-实现方案.md)。
  - **0.3.5 交互、模型与兼容性修复批次**：弹药生产线移除单次切换改为实时总需求/零量「单价」；三款饮品（格瓦斯、鱼雷果汁、图林根肠啤酒）改用饮用动画并更正图林根肠中文文案；移除标靶刷怪蛋，无有效信标的游离海空靶受击即消失；演习靶场信标限制仅水面放置（失水自动掉落）、近邻水域安全选点且潜靶夹于水底之上并远离信标底面、免疫 `IN_WALL` 及巡航防卡墙脱困；修复舰装核心掉落物客户端 `setUnlimitedLifetime` 原地抽搐；燃料桶改为常态原木/潜行木桶放置规则、修正 Z 轴顶底面贴图旋转、开放客户端只读流体能力并为物品补齐悬浮液量提示与 4 档动态取色视窗液位模型；三类缩放容器界面（`ManufacturingScreen`、`AmmunitionFactoryScreen`、`RiggingScreen`）统一补齐 `isHovering`/`hasClickedOutside` 外部坐标换算以兼容 Mouse Tweaks/JEI；甲板边灯、船坞与开发工厂模型补齐 `minecraft:block/block` 父级与手持变换，传送门框横梁新增 `HORIZONTAL_AXIS` + `rotate()` 对齐 Z 轴（维持版本 `0.3.5`）。
  - **夕张工程局、开发工厂装备解体与 20 节点科技树（`0.3.6`）**：建立统一 `NavalTier`（`3★–6★`）舰船/装备星级名称着色与悬浮星标；新增 `piranport:outfitting_blueprint`（舾装图纸）及三类遗迹/末地城显式核心名单与打捞补位（保留前哨站列克星敦），艾拉商店新增周常限购 2 次舾装图纸；开发工厂开放第三页签「装备解体」（金属粒回填 12 格缓存、舾装图纸直发背包、零返油，先修再拆守恒）并接入精密维护折扣与三大产线开工工期冻结；抽象通用 `AbstractPortNpcAnchorBlock`/`BlockEntity`（按 `profileId` 隔离冷却与防重叠站位）实装「夕张工程局」（`piranport:engineering_bureau`）、不落盘「夕张」（`piranport:port_yubari`）、5 分支 20 节点全数据化科技树（20 份 `engineering_nodes/*.json`）与 4★/5★ 定向整备（18 项成品，无蓝图、剔除 `experimental_coilgun`），20 节点全运行态钩子完整闭环。规则见[4.1.2实现方案](../docs/designs/4.1.2-夕张工程局与装备整备-实现方案.md)。
  - **港区中枢提督府、提督终端、港区商店与港区餐厅（`0.3.7`）**：实装「提督府」（`piranport:admiralty`，主世界 `25×25×25` 领域扫描与青色线框预览、零扣核心秘书舰身份投影 `port_secretary`、收编日常/周常委托与 1/2/3 胖次简报直购、本地一站式跨建筑跳转）与「提督终端」（`piranport:admiralty_terminal`，主世界 `HarborRegistrySavedData` 零区块强载远程访问全港区设施）；将港务联络台升级为多币种分页「港区商店」（`piranport:harbor_shop`，替换死蓝图 `ella_bp_monitor` 为 `ella_bp_light_cruiser`、预留功勋/战备券分页）；实装「港区餐厅」（`piranport:harbor_canteen`，托管 `port_canteen_chef` 五舰娘主厨、原版食材换储备点退容器、3 档营业等级 60 菜全覆盖、16 道 Lv.3 餐食效果）并彻底退场海军锅/测绘台与自定义原版村民体系，补齐深海石砖/发光石/裂纹烧炼/咸牛肉装盘配方；移除夕张 3 条战报档案消耗并校准 4★/5★ 梯度、将蓝图扩印收紧为 `1→2`（2 钢+2 铝+3 纸+1 蓝染料），同步参照舰R v5.5.1 拆包核验索引精绘 13 套 `64×64` Slim 皮肤（共享 `port_humanoid_slim.geo.json`）与 `16×16` 战利品/终端图标；统一 `AbstractHarborFacilityMenu`/`AbstractHarborScreen` 零强载底座并修复工程局采集标签、空委托限购重置与主手蓝图交付等旧惯性缺陷（协议 `DataCatalogNetworking` `"4"`、`NpcNetworking` `"3"`，覆盖 `HB01–HB18`）。规则见[4.1.3实现方案](../docs/designs/4.1.3-港区中枢提督府与餐厅体系-实现方案.md)。
  - **港区学院、教官胜利号、单核 0–200 熟练度与 10 门核心战术（`0.3.8`）**：实装「港区学院」（`piranport:harbor_academy`）与不落盘「教官 · 胜利号」（`piranport:port_victory`），激活 `HarborFacilityType.ACADEMY` 接入提督府 `25×25×25` 领域与提督终端零强载远程访问；新增单核持久化组件 `ModDataComponents.RIGGING_TACTICS`（`RiggingTacticsData`）、`0–200` 熟练度成长闭环（`0/100/200` 分别解锁 `1/2/3` 槽与 `-5%/-10%` 装填耗油、守 `0.60×` 节油地板，`100–199` 实战 `0.65×` 衰减，支持实战击杀/有效航行/固定 XP+油弹实弹演习且严禁标靶友方刷取）与 10 门全数据化舰R风格机制错位核心战术（`data/piranport/piranport/core_tactics/*.json`，含「旱地行舟」与 `Tab` 战术轮盘双排自适应胶囊开关、固定原版 XP 点数辅导/一键结业、热重载安全休眠保档）；参照舰R v5.5.1 拆包核验索引精绘胜利号 `64×64` Slim 皮肤（全港区共 14 套独立皮肤）、学院方块贴图与全部 9 型深海敌舰 `128×128` 双区皮肤，同步修复潜艇裙甲与航母后发/甲板模型 UV 碰撞（三线协议演进为 `DataCatalogNetworking` `"5"`、`NpcNetworking` `"4"`、`PlayerRiggingNetworking` `"13"`，覆盖 `AC01–AC18`）。规则见[4.1.4实现方案](../docs/designs/4.1.4-港区学院胜利号与核心战术-实现方案.md)。
  - **深海具体型号 `SpecId` 全链路数据化与首批 24 份 `Α`–`Ψ` 梯队（`0.3.9`，Phase 1）**：在不新增舰种 `EntityType` 骨架的前提下，将 `AbyssalShipSpec` 扩展为结构化 v2 型号规范（`AbyssalHullClass` / `AbyssalTier` / `AbyssalKillRewardTier` / `AbyssalShipIdentity` / `AbyssalShipVisual` / 客户端瘦身同步视图 `AbyssalShipClientVisualSpec`），严格隔离服务端完整目录与客户端轻量视觉目录（并在停服事件彻底复位防串档）；`AbstractAbyssalShipEntity` 补齐 `DATA_SPEC_ID`/`DATA_FLAGSHIP` 同步、骨架兼容三级回退、`homeDimension` 跨维度锚点清理（同步修复补给舰直写锚点）、`getTypeName()` 型号译名（玩家命名牌永远优先）、`getDefaultLootTable()` 型号覆写掉落与 `BOSS` 阶位独占 `ServerBossEvent`（按 `trackingPlayers` 精确绑定并随 `onRemovedFromLevel` 与热重载清零）；`AbyssalShipEntityRenderer` 按实体 `SpecId` 动态路由模型/贴图/动画/缩放与蓄力染色，雷达与 BVR 锁定 HUD 接入阶位边色、金色旗舰 `★` 星标及具体型号译名（`DataCatalogNetworking` 协议 `"6"`、`PlayerRiggingNetworking` 协议 `"14"`）；打通按型号阶位递进的熟练度/研修奖励、`KILL_ABYSSAL_TIER`/`KILL_ABYSSAL_SPEC` 委托计数与领奖门禁、`AbyssalShipSpawner` 统一工厂、`/piranport abyssal spawn|list` 指令及三大遗迹按难度与局部区域难度加权抽舰（含深海基地战列旗舰 `bb_xi_elite`）；随包实装 24 份覆盖全 10 舰种的 `Α`–`Ψ` 具体型号（总 35 份深海规格）、13 份高阶实体掉落表、18 张阶位涂装衍生皮肤及中英文译名。规则见[2.2.6深海舰队体系与机制扩展架构方案](../docs/designs/2.2.6-深海舰队体系与机制扩展-架构方案.md)。
  - **深海模块化武器、四级可插拔友伤、沙盒目标泛化与舰种 AI 分化（`0.3.10`，Phase 2）**：在纯领域层（`domain/abyssal/`）新增 6 槽可选武器负载（`MainBatterySpec` / `SecondaryAaSpec` / `TorpedoTubeSpec` / `AswSuiteSpec` / `MissilePodSpec` / `AirWingSpec`）、8 种舰种战术倾向（`AbyssalDoctrineArchetype` / `AbyssalShipDoctrine`）、四级友伤策略与统一地形破坏模式；`Config` `[abyssal]` 新增 `abyssalFriendlyFireMode`（默认 `SPLASH_ONLY`）与 `abyssalFriendlyFireDamageMultiplier`（默认 `0.25`），以 `AbyssalFriendlyFirePolicy`（含 `EnvironmentProvider` 扩展钩子）与 `AbyssalProjectileContext` 发射态快照治理全敌方弹种（直击穿模免伤且不触发深海内斗仇恨，默认低倍率溅射鼓励拉怪），同步解除敌弹 `!hostile` 硬编码地形锁改与 `Config` + `EventHooks.canEntityGrief` 双向一致（导弹破块含跨区块已加载守卫）；向深海全面开放 HE/AP（CA `0.30` / BC `0.38` / BB `0.45` / 旗舰 `0.50`，深紫 `#B85CFF` + 灵魂火曳光）/AA（含拦截来袭反舰导弹）、弹道解算深弹、多雷扇面、反舰/防空导弹试点（`bb_xi_elite` 反舰导弹与 `turret_dual_ii` 防空导弹）及多机种敌机联队（战斗/轰炸/空投敌雷鱼雷机/侦察机）；`AbstractAbyssalShipEntity` 索敌泛化为 `LivingEntity`（优先玩家 + 近距/贴脸攻击者反击 + `#piranport:abyssal_hostile_targets` 数据包标签，保护未参战村民与港区 NPC），`AbyssalWeaponRuntime` 与 `AbyssalDoctrineSteering` 接入全 6 类舰船实体（含潜艇 `SUB_AMBUSH_DIVE` 3.5m 伏击→6.5m 射后深潜撤离状态机与补给舰自卫/受击切向规避），24 份 `Α`–`Ψ` 型号 JSON 全部注入差异化武装与战术倾向。规则见[2.2.6深海舰队体系与机制扩展架构方案](../docs/designs/2.2.6-深海舰队体系与机制扩展-架构方案.md)。
  - **深海轻量向量编队与五大阵型（`0.3.11`，Phase 3）、核心皮肤绑定、深海耐久节奏重构与实机 6 项问题修复**：在纯领域层新增五阵型枚举/几何与行为参数（`AbyssalFormationType` / `AbyssalFormationRole` / `AbyssalSquadState` / `AbyssalFormationGeometry` / `AbyssalFleetCatalog`）及 `AbyssalFleetDataLoader` 加载 6 套内置编队数据包（`data/piranport/piranport/abyssal_fleets/*.json`）；新增维度级 `AbyssalSquadManager` 与 `AbyssalFleetSquad`（8t 节流刷新、共享态势板 `100t` TTL 与侦察阵亡衰减、轮型/复纵护卫卡位、波次错峰与斩首破阵 `ACTIVE→SHAKEN(50t)→BROKEN` 及 Boss 一次性副旗舰交接、零强载矢量避障防堆叠、补给舰 24 格内 `-10%` 冷却维护不回血），接入三大遗迹分块持久化 `SquadId` 编队驻军与 `/piranport abyssal fleet list|spawn|inspect` 指令；全量重平衡 34 份深海型号血量/护甲（DD `40–75` / CL `70–125` / CA `125–200` / BB `260–330` / `bb_xi_elite` `420`）；实装核心绑定舰娘皮肤与全界面预览（`ShipgirlSkinResolver`、`AbstractClientPlayerSkinMixin`、`ConditionalArmorLayer`/`ConditionalCapeLayer`、船坞/初始舰礼包/港区学院头像与 3D 预览）及创造模式燃料桶不耗桶/`Shift+左键` 瞬满油；同步修复 6 项实机反馈：海上遗迹水下底座精简为确定性角柱/分跨边柱高脚柱基（`MarineStructureHelper#extendOffshorePillarsToSeabed`）并移除四类遗迹漂浮深色橡木台阶、击杀深海实体自动授予原版「怪物猎人」（`minecraft:adventure/kill_a_mob`，排除演习标靶）、深渊海域改为 `104 quart` 蜂窝盆地 + 域扭曲场并按 `#minecraft:is_ocean` 注入彻底消除碎斑与内部蓝水矩形缝隙、副炮近防放行浅水（`<=4` 格）与主动锁敌水下敌怪（仍守潜艇隐匿）并改用三点纯方块视线 + AA 弹水下起爆 + HUD `hasSecondaryGun()` 守卫、甲板边灯升级为六面贴合（`FLOOR`/`CEILING`/`WALL` 12 变体块状态）并修正 2 份 `.nbt` 模板倒挂灯。规则见[2.2.6深海舰队体系与机制扩展架构方案](../docs/designs/2.2.6-深海舰队体系与机制扩展-架构方案.md)。
  - **深海传送门激活、深海意志世界最小骨架（`M1 + M2`）与双维归航浮标（`0.4.0`）**：实装立式自由矩形水门校验（`AbyssalPortalShape`，内空 `2–21×3–21`、兼容浸水与破框复水连锁熄灭）与原生 `Portal + SimpleWaterloggedBlock` 传送门方块（`AbyssalPortalBlock`，`20t`/`1t` 蓄力，屏蔽炮弹/舰载机/标靶/`BOSS` 穿门），接入永久复用「深渊罗经」（原 `abyssal_tuning_key`，同步将 3 件开门材料显示名升级为 `深海信标核`/`无序意志碎片`/`深渊罗经`，ID 不变）；注册 `ModPoiTypes.ABYSSAL_PORTAL`（`128` 格真圆既有门复用、完全允许深水门且仅两面被实心块彻底封死时就近新造门 + `AbyssalSpawnGuard` 零阻塞 `getChunkNow` `32` 格禁刷安全区）与 `AbyssalPortalForcer`（`1:1` 映射、动态 `getSeaLevel()`、进深海生成 `11×11` 半潜浮箱归航泊位且零免费油桶/浮标、回主世界改走轻量 `4×5` 标准门并避开方块实体不拆家）；零 Mixin 纯数据包落地 `piranport:abyssal_will`（`min_y=0 / height=320 / sea_level=127 / fixed_time=13500 / natural=false`，实心深海底盘、无洞穴矿脉）及 3 核心群系（`darktide_ocean` 低礁 / `shrouded_fjord` 高崖浓雾+`FULL 0.5×` 友伤环境覆写 / `crimson_tide_sea` 暗礁）与海底微光特征，同步升级 `AbyssalBiomeFogEvents` 多群系平滑雾效；新增独立于主世界的 `AbyssalDimensionPatrolSpawner`（`70%` 单舰 + `30%` 微型编队且预检全体成员水深/岸壁/安全区落点与零阻塞群系采样、`[abyssal]` 3 项独立配置）、首批 4 份 `TIER_4` 规格（`dd_tau_iv`/`ca_kappa_iv`/`bb_xi_iv`/`ss_chi_iv`，全仓共 28 份具体型号）与 2 套微型巡逻编队（共 8 套编队）；新增主世界与深海双维陆海两栖「归航浮标」（`piranport:homing_buoy`，燃油桶 4 格充能退空桶、开阔水面漂浮布设与安全复活耗 1 格且末地凯旋不扣、拆毁清充能、下界/末地禁充能且绝不爆炸）、雷达海图深海维度适配（`SeaChartNetworking` 协议 `"3"`、`56` 格深渊阈值、深海色板、零强载最近 2 处活跃传送门 POI 标点）及 2 条探索进度（`enter_abyssal_will`/`bind_homing_buoy`）。规则见[4.3.1实现方案](../docs/designs/4.3.1-传送门与深海维度底座-实现方案.md)。
  - **双维度海域战役、战备券、跨维终端中继与全结构密度可配置（`0.4.1`，`M3`）**：注册零 Mixin `ConfigurableSpreadPlacement`（`piranport:configurable_spread`）与 `Config` `[worldgen]` 6 项结构密度倍率（`0.0 / 0.25..4.0`，覆盖主世界 5 类既有遗迹与双维度海域战役浮标塔），同步消除 `MarineStructureHelper` 禁用源幽灵互斥并升级 `SeaChartScanner`/`SeaChartHandRenderer`（`160×64` 10 列图集、已加载真点优先保底与缓存漂移失效）；落地主世界与深海意志世界 `5×5` 半潜指挥浮标塔结构（`SeaCampaignSiteStructure`/`CampaignCommandBuoyBlock` + 4 态贴图与 BER 四方位 72 格光柱及悬浮铭牌）、9 份数据化战役科目（`data/piranport/piranport/sea_campaigns/*.json`）与 4 份新 `TIER_4` 规格涂装（`cl_theta_iv`/`bc_mu_iv`/`cvl_pi_iv`/`cv_sigma_iv`，全仓共 32 份具体型号），实现浮标静默待机、射控右键硬穿透、潜行持物只读查询、免费普通/双手统一战报档案高难双轨开战（首波受阻原子零吞票）、整波原子刷怪与卸载感知重试、战中 72 格巡逻抑制、仅计参战者 15 秒脱战短防抖、和平模式禁开/即刻中止、禁穿深海传送门与安全孤儿清理；胜利即刻转入单站冷却（权威冷却与首通记录持久化于 `CampaignRewardSavedData` 防浮标卸载丢失），全参战者奖励解耦入库（48000t TTL，满包安全掉落，支持右键一键领奖，存在未领奖励期间防破坏与防爆）；新增「战备券」（`piranport:requisition_ticket`）与「跨维中继核心」（`piranport:dimensional_relay_core`，双双列入 `CanteenMath` 禁品），改造港区商店支持多币种（`TROPHY`/`REQUISITION_TICKET`/`MERIT` 空安全拒绝）并上架 `port_ella_requisition.json`（中高级蓝图、`ONE_TIME(1)` `4★/5★` 核心保底直兑、周限应急补给及全局首次深海领奖后解锁中继核复购）；新增 `CrossDimensionalTerminalRecipe` 独立组件 `TERMINAL_CROSS_DIMENSIONAL` 无序升级提督终端（保留 `ADMIRALTY_LINK`、同物品防借壳校验）与战时 128 格终端信号干扰/优雅关窗，配套 2 条战役进度（`first_sea_campaign`/`ominous_sea_campaign`），`NpcNetworking` 升至 `"5"`。规则见[4.4实现方案](../docs/designs/4.4-海域战役与战备券-实现方案.md)。
  - **深海决战主副岛、区域 Boss「帕奇娜」、功勋经济与首批 6★ 传奇核心（`0.4.2`，`M4`）**：注册零 Mixin 伴生结构放置器 `AbyssalCompanionPlacement`（`piranport:abyssal_companion`，反算 3×3 主岛网格、密度 `0.0` 严格短路零幽灵副岛）与 `Config` `[worldgen]` 第 7 项密度配置 `decisiveMainIslandDensity`（上限 `2.0`），在 `piranport:abyssal_will` 落地 5 片开放环湾主岛（`abyssal_decisive_main_island`，`IDLE` 态 100% 静默）与 `8–11` 区块环带三类伴生副岛（`Sub-A` 飞行跑道 / `Sub-B` 岸防要塞 / `Sub-C` 潜艇浮坞，持久化主题守军与和平保留中继塔），深海战役站点接入 `exclusion_zone` 互斥避让，海图启用 `KIND_DECISIVE_MAIN_ISLAND (9)`（与主岛 5 点开阔深水校验对齐）；实装「决战主岛中枢信标」（`piranport:decisive_command_beacon` 四态 + 冲天光柱 + 仅战中/待领奖 1 格防拆、周边方块全程自由拆建、潜行只读查进度与副岛方位距离）、外围 4 协防炮台零改块寻空+水面浮台及副岛中继塔无归属击毁 `y+1` 直爆 1–2 功勋与跨区块实时削弱同步；新增区域 Boss「帕奇娜」（`piranport:abyssal_decisive_boss`，`1.3×2.5`、三阶段固定节奏、共享 `AbyssalAirWingController` 联队、双发 `SY-1` 反舰导弹、P3 前兆锁点低伸弹道饱和齐射、`DIAMOND` 护卫编队及零原版伤害免疫）、维度级 `DecisiveClusterSavedData` 与共享宝库独立决战分支（0 削弱硬闯 `+50%` 功勋、全球首次领奖 100% 必掉实验电磁炮、零串台 M3 中继核心）、战报档案满配复战与 2 条决战进度（`first_decisive_victory`/`decisive_unweakened_clear`）；新增「功勋」（`piranport:merit_medal`，列入 `CanteenMath` 禁品）并激活港区商店功勋页 5 项单向兑换（严禁出售战报档案、战备券页新增周限战报档案单向出口），实装首批 2 艘 6★ 传奇舰装核心「密苏里（BB-63）」「大凤」（独立核心贴图与 `64×64` Slim 皮肤、`ShipyardMenu` 过滤无配方传奇舰、配装例外白名单 `legendary_ships.json` 且大凤 16 寸主炮保留统一软惩罚），保持零新增 Mixin 与零协议号升级。规则见[4.3.3实现方案](../docs/designs/4.3.3-决战主副岛与功勋体系-实现方案.md)。
  - **美工补缺：全模组物品、方块、设施、连接材质与 48 道餐厅菜肴全面重制（`0.4.3`，`4.5`）**：遵循[全模组统一美术规范](../docs/art/全模组统一美术规范.md)（v3.4）完成包 1/2/3A/3B/5/5B 及独立核心与美食批次——新增零前置纯客户端连接材质引擎（`ConnectedTextureModel` / `ConnectedTextureRegistry` 与 `ClientConfig#enableConnectedTextures`）并重制全部 33 块深海建材（含 6 套紧凑 CTM 图集）、三维瘦柱 `AbyssalStonePillarBlock`（完整上下基座+缩进中段柱身）及矿物存储块，移除死图 `block/shipyard.png`；重构双维度战役浮标与决战中枢信标为星辉风悬空共鸣核心（生成抬升 1–2 格 + `FloatingCrystalRenderer` 自旋）并立体化归航浮标与演习靶标（`naval_target_buoy` 改 3D 物品继承）；按 `16.0 px/格` 与 1:1 比例尺重制港区五大设施（提督府升级为 `1×2` 舰队经纬地球仪战略台 + `AdmiraltyArmillaryRenderer`/`AdmiraltyItemRenderer` 世界与物品双端反旋经纬环动画，商店改 S1 条纹雨篷柜台，餐厅改 R1 舰R蓝白菱格抽油烟罩吧台）；全量精修 29 枚高优 2D 物品（三货币统一 `16×16`、八弹种与 `depth_charge`/`hedgehog_projector` 按舰R同源重绘），实装 12 枚舰装核心四层运行期解耦渲染（`64×64` 原版立绘像素头像 + `32×32` 稀有度实时染色海事外框/角标，零 Mixin `DynamicIdentityItemModel` + `ItemColor`）；将食物体系精简对齐至 48 道舰R官方餐厅菜肴（46 正餐 + 2 官方联动彩蛋，移除 12 非舰R派生项与废弃盘装咸牛肉配方，修正 `shrimp_tempura` 与 `bolognese_lasagna`，开放 `royal_naval_salted_beef` 直食并继承 Lv.3 效果、`american_burger` 继承 Lv.3 效果）并全量落地 `16×16` 农夫乐事风原生像素图，实现全仓 2D 物品硬错 0 与全仓软告警清零（0）。详见[4.5 现网资产统一修整方案](../docs/designs/4.5-现网资产与建筑风格统一修整-实现方案.md)。
  - **决战主副岛模块化 `.nbt` 重制与百米深水复合基础（`0.4.4`，`4.5` 包 4）**：落盘 6 份唯一 `DataVersion=3955` 模块化 `.nbt` 模板至 `data/piranport/structure/abyssal_decisive/`（`main_hub` 保留 `2` 格悬空核心净空与四向登岸台阶、`main_breakwater_turret`/`main_breakwater_command` 按 `worldSeed` 四象限随机旋转唯一战列舰宝塔司令塔并守 `7×7` 炮台净空与 `≥31` 格十字航道、`sub_a_airfield` 外悬航母跑道与西偏 Pri-Fly/烟囱舰岛、`sub_b_fortress` 三阶八角双非对称立体测距塔要塞、`sub_c_port` 半潜 U 形 `9` 格潜航通道与双实心箱型龙门吊，全员 0 额外箱桶）；`DecisiveMainIslandPiece`/`DecisiveSubIslandPiece` 与 `ModStructurePieceTypes` 升级为 `TemplateStructurePiece` + `StructureTemplateType`，接入 `AbyssalMarineWeatheringProcessor` 干室护罩与 `DECISIVE_COMMAND_BEACON` 保护、同源数据标记刷信标/中继塔与开阔水面防卡岸守军及模板恒定水线基准 `baseY+3`；新增 `MarineStructureHelper#extendDeepOceanPillars`（5 格阶梯防浪裙板 + 内收 `2×2` 承重桥墩 + 每下潜 12 格含水钢格栅水平桁架，严守 `chunkBox` 裁剪与 `Sub-C` 零海底长桩浮坞豁免）；离线预览图归档至 `../docs/art/remediation-0.4.x/pack4/`。详见[4.5 现网资产统一修整方案](../docs/designs/4.5-现网资产与建筑风格统一修整-实现方案.md)。
  - **0.4.4 后续美术与渲染修整（维持 `0.4.4`）**：将 48 道舰R官方餐厅菜肴贴图由 `16×16` 升格为 `32×32` 农夫乐事风无损 1:1 原生像素稿（`T1–T6` 六档器皿体量、`royal_naval_salted_beef` 改纯橡木箍桶、9 道直斜/内收底盘修整为对称凸椭圆弧，全员零半透明、零纯黑 `#000000`、`≤32` 色、`isolated < 10`；同步更新 `verify_resources.py`、`art_lint_manifest.json` 与 `art_lint.py` `32×32` 食物 `≤32` 色软上限，终稿与历史备份归档于 `../docs/art/remediation-0.4.x/foods/`）；单独柔化除 `guided_torpedo` 外其余 7 枚 `32×32` 弹药的 1px 外轮廓（保留 100% 内部像素不变，亮暗双阶选色边 + 直航鱼雷水泡海蓝描边，全员维持 `≤14` 色，备份与三档对照归档于 `../docs/art/remediation-0.4.x/ammo-borders/`）；修复 `DynamicIdentityItemModel` 四层合成模型未覆写 `applyTransform`/`getRenderPasses` 导致被 `BakedModelWrapper` 剥壳回退裸头像并将外框稀有度色误染至立绘的缺陷（`FRAME_RIM_TINT_INDEX = 1` 与 `ModClientEvents` 同步隔离）。
  - **艾拉 v2.2 与列克星敦（Base `29`）三端兼容萌系体素模型单份实装（`0.4.5`，技术验证里程碑）**：基于仓外零复制共享基座 `../docs/art/shipgirl-pilot-ella-20261206/shipgirl_cute_rig.py`（v1.4，方案①软萌圆头 + Col 3 低重心五官 + 整数列无缝闭眼片 + 100% 二值 Cutout 安全 + 零缩放 `BackpackLocator` `[0, 17.6, 2.30]`）完成首批 2 位角色单份入包（`geo/npc/port_ella.geo.json` + 原地 `512×512` `textures/entity/npc/port_ella.png`、`geo/npc/lexington_cv2.geo.json` + 原地 `512×512` `textures/entity/npc/ships/lexington_cv2.png`），共用包内唯一 `animations/npc/shipgirl_cute_base.animation.json`（29 项纯标准 Molang 动画，零重复 geo/animation 块）；列克星敦经同屏对比后选定未改海军领连衣裙立绘 **`base` (`29`)** 实装（改造版 `kai 1029` 保留于 `../docs/art/shipgirl-lexington-cv2-20261206/`，未改版归档于 `../docs/art/shipgirl-lexington-cv2-base-20261206/`）；新增 `NpcCatalog#hasCuteShipModel`/`shipGeoModel`/`shipAnimation` 纯领域路由接入 `PortSecretaryEntity`、`PortCanteenChefEntity`（英美主厨）与 `admiralty.json`，`PortNpcRenderer.DEFAULT_TEX` 与 `AbstractPortNpcEntity.DEFAULT_SKIN` 改指 `textures/entity/npc/port_yubari.png`（剩余 14 张 `64×64` Slim 皮肤保持独立），`PortNpcRenderer` 切模/切动画自动重建 `PortNpcGeoAnimatable`、`PortNpcGeoModel` 兼容 `head`/`Head`；`ShipgirlSkinResolver` 无显式 `visuals.json` 覆写时拒绝将 `512×512` 图集套用至原版 `64×64` Slim 玩家网格，船坞 3D 转盘选到已升级舰娘时直接渲染 `ClientNpcPreviewCache#shipPreview`，船坞与学院列表头像改由 `drawShipListIcon` 复用包内 `64×64` `textures/item/rigging_core/<ship>.png`。
- 其他军工制造设施、完整烹饪设施、树木作物及深海居所/皮兰港/女仆联动仍是路线规划，不能描述成已完成。

数量为上述日期的快照，增加或移除注册项后重新核实，不为维持文档数字而限制正常开发。

## 4. 目录及职责（0.2.13 方案 B 收口结构）

主源码 `src/main/java/com/lex0v0/piranport/` 根包仅保留入口 `PiranPort` 与公共配置 `Config`（ArchUnit `R6` 守卫），其余全部收拢至 **9 个业务/表现域 + `util`**（共 10 个顶层子包）：

| 路径 | 职责 |
|---|---|
| `PiranPort.java`、`Config.java` | 通用模组入口（含 Mod 总线显式注册，ArchUnit `R8` 守卫）与七分组公共配置（`general`/`logistics`/`rigging`/`equipment`/`combat`/`abyssal`/`worldgen`，双语 TOML 注释） |
| `client/` | 客户端入口 `PiranPortClient`、`ClientConfig`、纯数据缓存 `ClientRiggingCache`（`R2`/`R3` 守卫）、`client/event/`、`client/gui/hud/`（战斗/状态 HUD、齐射多槽高亮、3D 投影、缩放、战术轮盘含友伤保险）、`client/gui/screen/`（舰装、制造设施、靶场信标、初始舰礼包与港务官「艾拉」界面）、`client/gui/theme/`（`NavalGuiTheme` UV 连续九宫格海军蓝窗口引擎）、`client/render/`（`abyssal`/`blockentity`/`combat`/`item`/`npc`/`rigging`，GeckoLib 严格限定于 `client/render..` 满足 `R7`；含零 Mixin `DynamicIdentityItemModel`） |
| `content/` | 全部游戏世界内容物：`content/advancement/`（图纸进度谓词）、`content/block/`（燃料桶、制造设施、演习靶场信标、遗迹建材与海军锅/港务测绘台/港务联络台）、`content/blockentity/`（制造设施、靶场信标与 `HarborLiaisonBlockEntity`）、`content/effect/`（5 项不可牛奶净化专用状态）、`content/entity/`（`abyssal` 深海九舰与要塞炮台/靶船、`combat` 炮弹/深弹/鱼雷/导弹/舰载机及 `NavalFactionPolicy`、`npc` 港务官「艾拉」与 `NpcTransactionService`）、`content/fluid/`、`content/item/`（`blueprint`/`equipment`/`food`/`rigging` 与初始舰礼包/雷达海图）、`content/menu/`（舰装、制造设施、靶场信标、初始舰礼包与港务官菜单及共享 `ShipCargoMenuBridge`）、`content/recipe/`（船坞/工厂/弹药线/图纸配方与 `FactoryCatalog`）、`content/worldgen/`（油湖、硝土簇、深渊海域群系、海洋遗迹与雷达海图扫描器） |
| `data/` | 服务端数据包加载器（`ShipDataLoader`/`EquipmentDataLoader`/`RiggingMountDataLoader`/`AbyssalShipDataLoader`/`RiggingFitExceptionDataLoader` 及 6 类 NPC/礼包/村民交易加载器、`PiranPortDataEvents` 同步与 `ServerStoppedEvent` 复位）及 `data/gen/`（`ModDataGenerators`、`ModBlockLoot`、`ModItemTagsProvider`、`BlueprintData`） |
| `domain/` | 纯领域模型与数学（ArchUnit `R4` 严禁依赖内容物/运行态/数据加载/Level/网络/事件/客户端）：`domain/abyssal/`、`domain/ammunition/`、`domain/combat/`（武器/舰载机规格与弹道纯函数）、`domain/equipment/`（装备目录与生存数学）、`domain/food/`（`FoodBonusData`）、`domain/npc/`（四级 IFF 枚举、并发安全 `NpcCatalog` 与确定性委托/变种数学）、`domain/rigging/`（逻辑挂点与配装适配/特许例外）、`domain/ship/`（舰船目录、舰种、国籍与 `ShipStats`） |
| `event/` | 通用 Game 总线事件（流体/燃料事件、食物 DataMap 加成事件、舰装生命周期与战斗事件、`NpcGameEvents` 首登礼包/退职重置/委托推进/空交易自愈/零强载简报解锁） |
| `network/` | 独立网络通道注册（`PlayerRiggingNetworking` `"14"`、`RiggingMenuNetworking` `"10"`、`ManufacturingNetworking` `"3"`、`AmmunitionFactoryNetworking` `"2"`、`TargetBeaconNetworking` `"1"`、`DataCatalogNetworking` `"6"`、`SeaChartNetworking` `"3"`、`NpcNetworking` `"5"`）及 `network/payload/` |
| `registry/` | 全部延迟注册器（方块、流体、方块实体、组件、实体、状态、菜单、配方、Feature、创造栏、`ModPoiTypes` 传送门 POI、`ModDataMaps`、`ModCapabilities`、`ModAttachments`、`ModDamageTypes`） |
| `rigging/` | 玩家舰装与 NPC 权益运行态总控：`PlayerRiggingData`（含持久化 `ActiveSortieRecord`、截断血量存返与 `weaponsFreeMode`）、`rigging/npc/PlayerNpcLedgerData`（死亡保留）、`RiggingTransformRules`、战斗/生存/舰载机/双池 IFF 感知追踪总控、`FireControlLockState`、`MuzzleResolver`、`PlayerRiggingSummary` |
| `util/` | `util/ModLog.java`（唯一日志与 5s 聚合出口，`R5` 守卫）与 `util/text/`（分类、数值格式与搜索文本工具，无客户端依赖） |
| `src/main/resources/`、`src/generated/resources/` | 手写与 DataGen 统一生成的 912 份 JSON 资源（含 `src/generated/resources` 89 份掉落/标签/图纸/末地城 GLM 数据，零同路径重复） |
| `../dev/1.21.1-neoforge/test/` | 零游戏启动 JUnit 5 单测与 ArchUnit `R1–R9` 架构守护（外置，需 `-PwithLocalTests=true` 加载，不进入发行 jar） |
| `../dev/1.21.1-neoforge/gameTest/` | 按域分包（`client`/`combat`/`data`/`manufacturing`/`rigging`/`world`）的 GameTest、客户端冒烟检查及 `WorldgenAcceptance` 实世界维度验收；测试夹具不进入发行包 |
| `../dev/1.21.1-neoforge/tools/` | `run_acceptance.py`、`verify_resources.py`、`art_lint.py`、`art_lint_manifest.json`、`render_art_wall.py`、`acceptance_coverage.json`、`setup_acceptance_helpers.py`、`generate_food_placeholders.py` |
| `../docs/` | 根目录保留 `策划书.pdf`、`开发日志.md`、`体验优化与机制简化待办清单.md`；其余按 `designs/`、`tables/`、`guides/`、`art/`、`gui/` 归档 |
| `run/`、`build/`、`.gradle/` | 本地运行/构建/缓存目录，不纳入发行资源或 Git |

入口保持注册与生命周期挂接职责；三台制造设施共用 `content/block/FacingMachineBlock`（简化粗轮廓 `VoxelShape`，`AABB <= 16`、体素网格 `<= 1000`），船坞与开发工厂共用 `Manufacturing*` 基类与 `ShipCargoMenuBridge`；开发产物目录 `FactoryCatalog` 随 `EquipmentDefinitions` 修订号动态刷新。

Java 控制台输出统一使用 `util/ModLog`（ArchUnit `R5` 守卫），`debugLogging` 默认 `false`，仅控制本模组 DEBUG，流体与世界生成约 5 秒汇总；规则见[日志说明](../docs/guides/日志-实现说明.md)与[输出清单](../docs/tables/日志-输出清单.xlsx)。

代码注释采用简短的中文单行注释（Java/Gradle 使用 `//`，Python 使用 `#`），概括类或模块职责、主要处理阶段和关键约束；复杂设计写入实现方案文档。

## 5. 修改代码时必须维持的行为

### 5.1 注册、资源与客户端边界

- 通用注册顺序为流体、方块、方块实体、数据组件、Feature、物品、配方序列化器、物品子判定、创造栏。不要在对象注册完成前主动解引用延迟注册项。
- 保持资源命名空间 `piranport`，跨模组材料标签使用 `c:`，原版交互使用对应 `minecraft:` 标签。
- 同名 block 和 item 标签属于不同注册表，要分别维护，不能互相替代。
- 手写与生成资源不能占用同一个相对路径。更改生成掉落表/标签时先修改 provider，再运行 `runData`；核对并保留生成结果。
- Minecraft 1.21.1 的资源目录在本项目中使用 `recipe`、`loot_table`、`tags/item`、`tags/block` 等单数命名，不照搬旧版本路径。
- 数据生成 `.cache` 与 GameTest 类/模板不得进入发行 jar。客户端扩展和渲染调用只在客户端加载期执行。
- 原油与燃油的自然传播不得替换水源、流水或含水方块；下落至水格上方时停留并按原有衰减横向铺开。倒桶继续使用原版`BucketItem`路径，仍可在目标水格放置油源，不应用自然传播保护。
- 两种油沿用原版水的32帧纹理布局及静水2 tick／流水1 tick帧时长；原油alpha为242、燃油为原版180；纹理已重着色，客户端tint固定白色。原油主色`#1B1B1B`，燃油参考柴油动力1.21.1分支柴油主色`#C19E57`。两种桶沿用原版水桶轮廓与金属像素，仅桶口液体改色；燃料桶方块另议。
- 硝土块普通采集按`minecraft:shovels`判定：锹固定4个硝土，空手及其他工具2–4个；时运不增加，精准采集优先掉方块，爆炸衰减沿用原规则。
- 所有物品（含舰装核心）的归属行可见性沿用原版。`ModTooltipEvents` 仅在 `piranport` 物品已有 `itemGroup.piranport.main` 归属行且位于本模组说明上方时，将原组件移到最后一条本模组说明下方；没有原版归属行时不处理。不补齐、隐藏、去重或重新着色，不设核心例外，不管理其他模组添加的归属提示；标题、F3+H 信息、其他组件与外部物品保持原样。

### 5.2 燃料桶

1. 默认每格 16000 mB（16 桶）；有效同轴二格共享 32000 mB（32 桶），每格独立保存。`fuelBarrelCapacity` 配置单格容量（1–1073741823 mB），双格为两倍。降容保留现存超额流体，灌入受新容量限制；第三格独立，不拆散已有配对。
2. 两格非空流体必须同时满足流体种类和组件相等。所有流量调整保留组件，不把元数据丢弃后合并。
3. 竖直 master 为下格，水平为先放置格，同 tick 按坐标排序；填充 master 优先，抽取另一格优先。切轴前先结算，再断开和重连。
4. `SharedHandler` 每格对象身份稳定，动态解析伙伴；关系变化显式 `invalidateCapabilities`。旧引用不能继续操作已移除的实体或拆分前的另一格。
5. `SIMULATE` 不修改流体、连接或存档状态；`EXECUTE` 实际改变内容后标记区块保存并更新比较器。
6. 放置内容通过 `applyImplicitComponents` 在消耗物品前恢复，连接在 `setPlacedBy` 建立；不要重新引入在 `super.place` 之后读取最后一件物品的逻辑。
7. 玩家采集前优先填满剩余桶，多余内容随被采集桶掉落；非玩家移除不在战利品生成后再次搬油。掉落走正常战利品表和组件复制，不额外生成第二份物品。
8. 物品组件使用不可变 `SimpleFluidContent`，标识为 `piranport:fluid_content`。不要改回可变 `FluidStack` 组件；保持正常持久化与网络编码一致，内部旧格式不提供迁移。
9. 空桶使用可选流体编码按格保存，当前格式包含 Fluid、PlaceOrder、Partner 和 AxialConnectionAllowed。不写未使用的存储版本标记，不添加旧字段默认值或内部旧存档迁移。配置降容仍保留现存超额流体并允许抽取。
10. 查询不强制加载伙伴区块，不凭伙伴暂时不可用删除其流体。比较器声明支持输出，按当前总量/容量给出 0–15。

11. `fuelBarrelAxialConnection` 默认 true，只在新放置时记录为本格 `AxialConnectionAllowed`，新建配对双方都必须允许。开关变化不改已有桶，关闭期间放置的桶在重载、切轴及重新开启开关后仍独立，拆下重放才采用当前值；直接读取当前格式字段，已有配对维持。配置降容后的孤立超额桶须抽至双格上限内才新配对；已有超额组分摊不截断，采集仍优先填满剩余格。

12. 连接刷新使用1 tick计划刻；20 tick低频复核由方块实体按坐标错开执行，不与即时刷新共用同位置计划刻，避免被原版去重延后。外观分段使用`axis`与`part=single/lower/upper`，按轴向空间坐标而非master决定两端。客户端仅接收共用流体与配置容量的显示快照，液位按总量计算，超额只封顶显示。横放标记保持朝上，渲染始终沿世界Y轴填充。低频复核配置及区块可用性，未变化时不发更新；快照不进入流体存档。连接端内衬延伸至共用边界，不能保留单桶式内缩。流体UV按位置固定为每格一个纹理周期，液位变化只裁剪，不能压缩整帧。

燃料桶没有物品槽，原版漏斗不能直接灌油；使用流体能力或桶交互。容器目前基于通用 FluidTank，不要在文档中误称已经强制只接收两种油。

### 5.3 世界生成

- 油湖先计算完整写入范围，再整体预检，全部通过后写入。检查可写边界、世界高度、受保护方块及方块实体；失败不能残留半截湖。
- 可替换地形由 `piranport:oil_lake_replaceable` 白名单限定。保持紧贴油体的底壳和连续侧壁，不覆盖建筑、基岩、容器或已有流体，不生成开放漏边。
- 沙漠砂岩、恶地红砂岩、热带草原石头；每个群系只挂对应材料的一套特征。地表半径 4–8、尝试 1/150；地下半径 4–6、尝试 1/50，采样 Y -32–16。
- 所有 placed feature 保持 biome filter。稀有度是尝试频率，安全检查会降低成功率；采样原点高度不是最终每个方块的严格上下界。
- 硝土特征一次成功只生成一簇 1–3 格，不把多次候选搜索误作多簇生成；保护天空暴露、流体及生成边界。
- 两个自定义配置 Codec 都校验 `min <= max`。更改配置字段时同步 JSON 和兼容读取逻辑。
- `/place feature` 使用 configured feature ID；强制命令跳过 placed feature 放置过滤，不能用于估算自然密度。


### 5.4 蓝图

- 仅注册 `ship_blueprint`、`equipment_blueprint`。`piranport:blueprint_content` 保存规范化、不可变的具体许可 ID，最多 128 项；家族由物品决定。未知 ID 保留，空白、未知或跨家族许可不能制造、合并、扩展或计入进度。
- 舰船许可共 9 项，不包含补给舰；未知许可按通用无效数据规则处理，不设置旧补给舰的迁移或转换分支。导弹发射器使用 `MISSILE_LAUNCHER`、`piranport:equipment/missile_launcher`，英文为 Missile Launcher。
- 舰船许可中文使用简称；舰船子类为“大型/中型/小型”，物品名为“大型船/中型船/小型船图纸”。装备家族下分“武器/设备/飞机”；许可说明只列已许可类型，归属行遵循通用物品规则。
- 合并按 2–4 个非空格计数，每格每次扣 1 张，固定产出 1 张许可并集图纸；即使输入内容完全相同也如此，不按参与格数或槽内堆叠量增加输出。扩展固定蓝染上中、原图居中、其余七格为纸；消耗原图后输出 8 张，无原图余留。使用 `c:papers`、`c:dyes/blue`，支持原版合成器。
- 扩展完整保留组件；合并要求许可与自定义名称以外的组件一致，不一致则拒绝。合并自定义名称相同才保留，否则恢复动态名称。所有匹配、预览和许可查询不得修改输入或额外扣料。
- 只向沉船财宝箱与埋藏宝藏追加奖励，数量分别为 25/50/25% 的 0/1/2 张、50/50% 的 1/2 张。每张独立抽取家族/子类/非空许可，分别产生数量 1 的对象；内容相同时也不主动合并，不添加 UUID。
- `allowsType` 最终确认具体产物；`allowsSubclass` 为有所覆盖，`coversSubclass` 为全部覆盖，两者不能混用。船坞已接入每件固定消耗一张：开工预留，完工扣除，取消不扣；查询接口本身不扣料。
- 两个进度按曾获得的舰船9项／装备15项许可独立累计，复合图纸可同时满足多项，不授予制造权限。复用原版 `inventory_changed` 与自定义集合包含判定；登录只补扫直接物品栏/副手，不逐 tick 扫描、不递归容器、不新增个人许可存档。

### 5.5 舰装核心

- 只注册 `piranport:rigging_core`。`rigging_identity` 只保存舰名与舰种 ID，船型从通用 `ShipType` 推导；蓝图引用同一类型，保留原有许可 ID。创建走 `RiggingCoreRules.create`，不在读取或普通 `/give` 时随机初始化。
- 四类内容分别使用不可变`ItemContainerContents`。类别由物品标签控制，所有写入与直接设置都校验；普通武器／设备每格一件，设备消耗品按物品上限堆叠。未知身份、标签变化及超额槽位不截断内容，新增受限而抽取可用。查询返回副本，模拟与显示无副作用。
- 允许普通潜影盒、收纳袋；拒绝核心及受支持容器中嵌套的核心，包括未初始化核心。核心自身可进入外层容器，外层容器不继承保护；插入时扫描，不逐 tick 扫背包。
- 燃油只接收本模组燃油，保留流体组件。容量随船型动态读取，与燃料桶配置独立；降容超额与异常身份保留现存油并允许抽取。
- 属性只汇总武器/设备栏中 `RiggingEquipment` 提供的加减值；备用库存与熟练度不产生收益，不另存最终属性。熟练度为每枚核心独立的 0–200 整数，初始 0；本阶段仅基础数据和读写接口，没有计时或自动增长。
- 核心掉落物保护按物品类型判断，免疫环境伤害并使用无限寿命标记；虚空和管理员移除仍允许发生。原始身份和内容不影响防护。
- 图标按舰名选择十个独立子模型；未知或不一致身份回退通用模型。Shift 按键与标题颜色只在客户端处理，共用逻辑不得加载客户端类。
- 核心归属行遵循通用原版显示规则，有原版归属行时移到核心说明下方；普通提示不补加。Shift详情首行按舰名ID读取独立`ship_class_line.piranport.<舰名路径>`文案，中文逐字采用舰R百科对应舰级栏，英文只对应翻译，不补号或修正资料；长春采用改造后“6607型3号舰”、逸仙“无番号”、U-47原文“U-47”。不向物品身份、舰船定义或网络增加字段；次行与船坞列表、模型说明及悬浮统一为“船型·舰种·国籍”。中文中点无空格，英文中点两侧各一个半角空格。

### 5.6 船坞

- 所有船型共用一个建造工位、一套图纸、任务、进度及产物；强化和改造图标标签锁定，不建立隐藏库存或空白页面。服务端单次事务控制开工、取消、完工；任务不绑定玩家，不自动续建。
- 图纸开工预留 1 张、完工扣除；余量可取，只允许完整许可相同且正常可堆叠的图纸补充。所有菜单取放和顶部自动化均保留最后一张，建造中禁用整槽交换。
- 十舰配方由数据包定义，费用和时间在开工时冻结。材料、燃油开工投入；取消退净钢铝、原始弹药及投入燃油。普通查询、模拟及失败开工均无副作用。
- 钢铝按 c: 块／锭／粒标签折算，先碎料后块；找零和退款为本模组锭粒。物品溢出依次缓存、当前操作者背包、掉落；燃油退款无法容纳部分销毁。
- 配方弹药需求必须为 4 的倍数；钢铝各 64 锭、弹药一组高爆弹等价值和时长 300 秒仅为初期倾向，不设为配方上限。
- 八弹种材料点数固定为高爆弹2、穿甲弹3、防空弹3、深水炸弹1、直航鱼雷3、制导鱼雷4、反舰导弹8、防空导弹6；全部通用，按缓存栏位顺序、整枚向上取整，不优化、不找零。弹药物品无专用悬浮，单枚和整叠点数仅在两制造界面的材料槽提示，不加类别行；弹药生产已接入独立生产线，战斗未实现。
- 生存拆除先取消当前任务，返还后缓存保存到不可变 shipyard_storage 组件；重放不恢复任务。创造拆除及无法采集（空手或低级工具）的生存拆除不掉船坞物品，缓存和取消返还的物品散落，燃油清除，不退款到创造背包。
- 顶部图纸；四侧材料和优先产物；底面只产物；流体四侧与底面。旧能力引用在实体移除后不可操作。燃料桶物品新增流体能力，容量跟随单格配置，保留组件及降容余量。
- GUI 油罐区使用鼠标携带容器，左键注入、右键取出；世界右键以点击开始时罐是否已满选择单一方向，尝试最大合法量，普通桶整桶转移。
- 窗口各自浏览，最后关闭者写回机器，不保存玩家 UUID。确认取消绑定任务标识；产物待取时按钮可点但不能扣料。
- 界面与网络公共路径不得加载客户端渲染类。方块和物品已接入独立模型、贴图及四向轮廓碰撞；快速建造、红石与比较器扩展留待后续，弹药合成由独立生产线提供。

### 5.7 装备物品

- 15类注册物品，21个耐久型号和2种普通消耗品；耐久装备不可堆叠，快修64、损管16。`equipment_identity`只保存型号ID；普通give不补身份，未知或跨类身份保持无效。
- `domain/equipment`保存不可变型号和细分；装备不含国籍，工厂仅按类别及文字筛选；不保留旧字段、参数重载或迁移入口。主炮四级、鱼雷两类、装甲三级；无导弹／雷达目标域细分。
- 原版MAX_DAMAGE／DAMAGE保存耐久。`retainBrokenEquipment`默认true，统一耗损和原版hurtAndBreak都保留归零件并禁用属性；false在后续实际耗损时销毁，不扫描旧件。飞机销毁时油随物品消失。
- 飞机只另存不可变燃油组件，容量2000mB、初始0；支持物品流体能力和纯模拟，只接收本mod燃油并保留流体组件。异常身份或超额油允许抽取。
- 核心武器栏接收武器／飞机，设备栏接收七类设备；普通装备每格一件，快修64、损管16；允许同型号重复装配，三项属性逐件汇总，当前全0。修改核心查询副本后必须写回。
- 禁止原版工作台、砂轮修理和铁砧双装备混修；单件改名保留。维修、作战、探测和工具效果未实现，不补伪零值战斗配置，开发工厂制造已接入，自动消耗、维修和作战保持未实现。
- 装备类别与适用细分合为一行，工厂列表、预览及悬浮共用`text/ClassificationText`；中文如“主炮·中型（轻）”“鱼雷发射器·潜用”“装甲·小型”，英文中点两侧留空格、括号用半角；无细分只显示类别。
- 装备图标直接在目标32×32网格上重绘，不将高清原图或生成图缩小作为成品；结合原作、实物资料和像素图标库主动选择角度与细节。用材质色阶和明暗分部件，不加统一外描边；原始照片只供观察。
- 创造栏列21个满耐久型号及2种普通消耗品，飞机空油；未知型号回退类别图标。逐型32×32贴图及来源见 `../docs/guides/2.2-装备-贴图来源.md`，物品归属行继续遵循原版规则。


### 5.8 开发工厂

- 一个开发工位、12格材料、16000 mB燃油、单图纸和产物；维修标签灰色锁定，无隐藏库存。
- 23项数据包配方明确区分model和item，快修每次8个，其余1个；费用、产量、种类及时间在开工冻结。图纸预留、余量取出和相同许可补充遵循船坞规则，完工扣1张，不自动续做。
- 钢铝、弹药规划复用`ManufacturingMaterials`；取消、物品溢出、拆除及燃油交互遵循船坞行为，容量独立。四资源正数及5–25秒为首批设计倾向，不作硬校验。
- 顶部图纸、侧面材料与优先产物、底面只产物；流体五面不含顶部。旧能力引用在实体移除后失效。
- GUI384×252，预览在96×48窗格内以两倍物品图标绘制当前产物，图标居中并保留四周留白；图纸范围内按15类多选和文字搜索，不提供国籍或细分筛选。任务与浏览独立，最后关闭者写回状态，无玩家UUID。
- 快修／损管为普通Item，无型号、耐久、修正或功能接口，保留设备和消耗品标签；两个COMMON背包消耗开关默认false，仅配置已接入，无自动治疗或免死。
- 两制造界面由`client/gui/ManufacturingGuiStyle`共用底图、标题、内沿边角、凹框、槽位、按钮和储罐。边框与底纹合成1547×1016贴图并平滑取样，裁去外周3逻辑像素的生成描边后九宫格取样，四角保持45×45原比例；外框及标签轮廓统一1逻辑像素、#397FA6，标题底带贴合内缘。不再用整数GUI像素重画装饰。不在窗口外绘制装饰，保留各自布局和交互坐标。旧船坞整页贴图与工厂窄条重复取样路径已移除。
- 工厂合成使用`empty_fuel_barrel_shaped`拒绝非空桶，不能吞油。完成复用`shipyard_complete`音效；内部旧结构不迁移。

### 5.9 弹药生产线

- 单工位，原料／产物各8格；仅铜、钢、铝、原版火药，无图纸、动力、燃油或红石控制。机器ID为`ammunition_factory`，新增铜粒和9:1拆合，不能让船坞／工厂误收铜。
- 炮弹／深弹4枚一次，鱼雷／导弹1枚一次；输入枚数换算有限次数，向上补足一次再限制材料上限。高爆火药3、穿甲2；鱼雷导弹采用加强后费用，完整数值以方案及军工表为准，不从成本重算固定制造点数。
- 每次开始只扣本次，粒→锭→块；找零缓存→四侧相邻接收接口→掉落，不因找零停产。整批入库后才计完成，缺料／产物空间不足暂停；中断完成当前一次后停止，无取消退款。
- 四侧输入原料并输出，底面只输出，顶面与全部流体能力关闭；产物存在时自动化禁止抽原料，产物清空后才开放。原料与产物不锁后续用量，产物槽禁止外部与GUI手动插入。
- 正常保存保留计划和进度，无离线补时；拆除清进度和次数、不退本次投入。正确工具仅保存两类缓存，其他无机器掉落的移除散落缓存；重放不恢复任务／浏览，不提供内部旧格式迁移。
- 需求跟随浏览弹种与枚数，不随任务完成递减；窗口临时浏览互不干扰，最后关闭写回机器一份状态，无玩家UUID。统一背景边框，右栏顶部居中显示“块锭粒可自动转换”，颜色沿用产量／耗时提示；下方槽组及箭头在y=40–148内居中，四段留白均4像素；需求悬浮只列需求，不附金属单位说明；需求标题下1像素分隔线、开关宽18像素，数量输入居中，弹药计数统一“枚”；客户端图标独立提交绘制，避免小图标被后续背景覆盖。

## 6. 构建、数据生成与静态检查

在项目根目录使用 JDK 21 执行：

```powershell
.\gradlew.bat build
.\gradlew.bat runData
python ../dev/1.21.1-neoforge/tools/verify_resources.py
```

`runData` 会更新 `src/generated/resources`；完成后检查差异，确认没有同路径资源重复，也没有误删手写内容。静态脚本使用 Python 3 标准库，无须安装第三方包。执行过 `-PwithLocalTests=true test` 后切回默认纯净发行构建时，统一运行 `.\gradlew.bat clean build`（清除残留的 `build/classes/java/test`，避免 Gradle 9 `:test` 误报 `did not discover any tests`）。

本地只读属性、权限、进程占用、网络连接及工具启动等问题按开发环境排查，不计为模组 bug，不写入开发日志；处理范围限定于已确认路径，不改动玩家数据或无关配置。

默认输出被占用时使用独立构建目录，避免停止用户进程或删除正在使用的输出：

```powershell
.\gradlew.bat -PbuildOutput=build/verification build
.\gradlew.bat -PbuildOutput=build/verification runData
```

客户端运行 `runClient`，普通服务端运行 `runServer`。它们不等于 GameTest 自动回归；启动前确认运行目录及数据范围。仅文档修改无需重复执行完整游戏启动。

## 7. 测试现状和验证标准

**历史结果：** 2026-10-22 修复阶段 `build`、`runData` 成功，17 个 required GameTest 全部通过。证据日志在本机 `build/review-20261022`；用例名称及覆盖范围保留在测试清单 O 节。发行 jar 排除了测试类、测试模板和 `.cache`。

**人工验收进度（2026-10-22）：** A–D 组按原定范围通过：A1、A2 启动由日志复核，A3–A6 及 B1–B6、C1–C10、D1–D7 已手工验收通过。A2 控制台 stop 正常保存退出仍待补验。逐项证据与范围保留在测试清单 P、Q 节。

**当前构建边界（2026-12-04，0.3.6）：** 默认 `build`、`runClient`、`runServer`、`runData` 仅使用发行源集 `src/main` 与 `src/generated`，不含任何仓内测试源码或测试依赖；97 项零游戏启动 JUnit 5 + ArchUnit `R1–R9` 单测（`../dev/1.21.1-neoforge/test/`）与 384 项 GameTest 及客户端冒烟夹具（`../dev/1.21.1-neoforge/gameTest/`）统一外置，显式传入 `-PwithLocalTests=true`（如 `.\gradlew.bat -PwithLocalTests=true test`）或运行统一 Python 脚本时自动加载。目录和命令见 [本地验证说明](../dev/1.21.1-neoforge/README.md)。

**当前 0.3.6 基线验证（2026-12-04 16:15）：** Windows / JDK 21 / NeoForge `21.1.259` 下，`python ../dev/1.21.1-neoforge/tools/verify_resources.py`（754 份 JSON 零重复）、默认纯净构建 `.\gradlew.bat build`（产物 `build/libs/piranport-0.3.6.jar`，3,677,678 字节，SHA-256 `58e7ecad6d87cd911e99adb8d955e1946cc07e88837f613e1a1115c19e8fad40`，排除测试类与 `.cache`）、外置单测 `.\gradlew.bat -PwithLocalTests=true test`（97/97 单测含 ArchUnit `R1–R9`）与全量自动化验收 `python ../dev/1.21.1-neoforge/tools/run_acceptance.py --client-smoke`（384/384 required GameTest、12/12 客户端冒烟检查与发行包纯净排除，证据 `build/acceptance/reports/acceptance/summary.json`，`executionId: 20261204T080702361499Z`）全量通过；自然世界生成沿用 `0.3.4` 基线。

**上一轮 0.3.4 基线验证（2026-12-03）：** Windows / JDK 21 / NeoForge `21.1.259` 下，默认纯净构建 `.\gradlew.bat build --offline`、外置单测 `.\gradlew.bat -PwithLocalTests=true cleanTest test --offline`（85/85 单测含 ArchUnit `R1–R8`）及 `python ../dev/1.21.1-neoforge/tools/run_acceptance.py --offline --client-smoke`（682 份 JSON 静态校验、85/85 外置单测、365/365 required GameTest、11/11 客户端冒烟检查与发行包排除）全量通过，产物 `build/acceptance/libs/piranport-0.3.4.jar`（SHA-256 `a34c61a3ba99f6932076bf3ca15a12a46655872ee3926ae14d099292d44e295e`），证据 `build/acceptance/reports/acceptance/summary.json`（`executionId: 20261203T134421152180Z`）。

**上一轮自动验收（2026-10-22，0.1.44）：** 已恢复历史 17 项，并补充 34 项，51 个 required GameTest 全部通过。当时取消测试目录忽略并保留源码和场景模板；当时的 `check` 只编译，实际执行使用 `runGameTestServer` 或统一脚本。普通 `test` 无 JUnit 用例；Python 报告防误判测试有 4 项，通过标准库 unittest 运行。

**上一轮蓝图自动验收（2026-10-23 02:04，0.1.49）：** JDK 21.0.5 / NeoForge 21.1.259，固定单张合并产出的构建、191 个 JSON 静态校验、71 项 required GameTest 及发行包检查通过。源码/发现/完成/通过数一致，包含同内容输入、背包/工作台、Shift 与合成器扣料；85 项覆盖中 59 项完整、26 项部分覆盖。证据为 `build/blueprint-merge-one-20261023/reports/acceptance/summary.json`。客户端资源沿用 0.1.48 验证，原有人工待验收范围保留。

**燃料桶自动验收（2026-10-23 14:33，0.1.51）：** JDK 21.0.5 / NeoForge 21.1.259，构建、191 个 JSON 静态检查、79 项 required GameTest 与发行包检查通过，源码/发现/完成/通过数一致。新增 8 项燃料桶配置及降容回归，包含数值边界、双向连接拒绝、放置策略持久化、旧桶保留及超额流体守恒；91 项覆盖中 65 项完整、26 项部分覆盖。证据为 `build/barrel-config-20261023/reports/acceptance/summary.json`，范围见测试清单 R 节。客户端与自然生成本轮未重跑，原人工待验收范围保留。

**配置资源验证（2026-10-23 14:36，0.1.52）：** 三项配置的名称与 `.tooltip` 说明均有中英文资源，中文说明与 Config comment 一致。构建、191 个 JSON 静态检查及发行包翻译一致性校验通过；本轮仅编译 GameTest，未执行游戏回归或启动客户端。证据为 `build/config-localization-20261023/validation.json`。

**当前蓝图自动验收（2026-10-23 14:56，0.1.54）：** JDK 21.0.5 / NeoForge 21.1.259 下，数据生成、构建、191 个 JSON 静态检查、79 项 required GameTest 与发行包检查通过；源码/发现/完成/通过数一致，包含移除许可的失效行为、114 种奖励候选及 9/14 项收集条件。双语名称、常量与 ID、发行包资源及军工表重算与格式保留校验通过；91 项覆盖中 65 项完整、26 项部分覆盖。证据为 `build/blueprint-types-20261023/validation.json`。客户端与自然生成本轮未重跑，原人工待验收范围保留。

**舰装核心自动验收（2026-10-24 03:07，0.1.61）：** JDK 21.0.5 / NeoForge 21.1.259 下，数据生成、构建、206 个 JSON 静态检查、103 项 required GameTest、发行包排除及独立客户端检查通过，源码/发现/完成/通过数一致。新增 24 项核心用例，客户端检查十个模型、回退、双语说明、改名标题颜色及 Shift/F3+H；4 项脚本回归通过。115 项覆盖中 79 项完整、36 项部分覆盖。证据为 `build/rigging-core-code/reports/acceptance/summary.json`；世界内真实铁砧、环境与外观、完整重启/跨维度、数据包重载和第三方容器仍待人工验收，自然生成未重跑。

**共享领域模型整理验证（2026-10-24 03:20，0.1.61）：** 舰船共用定义与 `ShipStats` 归入 `domain/ship` 后，构建、206 个 JSON 静态检查、103 项 required GameTest 和发行包检查通过；实际用例数一致，产物中旧模型类已移除。证据为 `build/domain-model-refactor/reports/acceptance/summary.json`。纯结构调整不新增功能计数或版本号；客户端、数据生成和自然生成未重跑。

**核心悬浮显示验证（2026-10-24 03:30，0.1.63）：** JDK 21.0.5 / NeoForge 21.1.259 下，构建、206 个 JSON 静态检查、103 项 required GameTest、发行包及独立客户端检查通过，实际用例数一致。客户端覆盖双语船型舰种合并与精确空格、真实渲染事件和组件收集阶段的创造栏归属过滤、空白核心与同名改名标题、非核心物品和其他组件保留。证据为 `build/rigging-tooltip-20261024/reports/acceptance/summary.json`；实际创造界面交互与既有人工项保持待验收，数据生成及自然生成未重跑。

**通用物品归属行验证（2026-10-24 03:36，0.1.64）：** JDK 21.0.5 / NeoForge 21.1.259 下，构建、206 个 JSON 静态检查、103 项 required GameTest、发行包及独立客户端检查通过，实际用例数一致；4 项验收脚本回归通过。客户端遍历全部 77 个注册物品，验证 76 个非核心物品的双语归属行补齐、说明末尾与 F3+H 前的位置、创造栏及重复归属去重、核心继续隐藏，以及标题、附加组件和外部物品保留。116 项覆盖中 79 项完整、37 项部分覆盖。证据为 `build/mod-tooltip-footer-20261024/reports/acceptance/summary.json`；实际物品栏和创造界面交互与既有人工项继续待验收，数据生成及自然生成未重跑。

**原版归属行顺序验证（2026-10-24 03:43，0.1.65）：** JDK 21.0.5 / NeoForge 21.1.259 下，构建、206 个 JSON 静态检查、103 项 required GameTest、发行包及独立客户端检查通过，实际用例数一致。客户端遍历全部 77 个注册物品及有效蓝图、十艘核心的普通/Shift 详情，覆盖原版有行与无行、仅在必要时下移、原组件对象与样式/数量保留、同名标题和第三方内容不变。116 项映射中 79 项完整、37 项部分覆盖。证据为 `build/native-tooltip-order-20261024/reports/acceptance/summary.json`；真实界面操作及其他归属显示模组兼容仍待人工验收，数据生成与自然生成未重跑。

**船坞自动与 GUI 验收（2026-10-24 08:14，0.1.71）：** JDK 21.0.5 / NeoForge 21.1.259 下，数据生成、构建、226 个 JSON 静态检查、136 个 required GameTest、发行包排除及主菜单客户端检查通过；源码、发现、完成、通过数一致，新增 33 项船坞回归。独立临时世界验证实际 GUI 同步、查询、取消确认与退款、点击建造，并生成六张截图。军工表追加两页参数并同步 7 个相关既有单元格，其余原单元格、样式、表格、筛选及冻结窗格保留，最终文件重新打开校验通过。134 项覆盖中 87 项完整、47 项部分；真实多人、第三方管道、完整重启／卸载、TNT 和创造采集保留人工范围。证据为 `build/shipyard-implementation/verification/final-validation.json`，详见船坞方案第 12 节；自然生成未重跑。

**单工位调整验证（2026-10-24，0.1.75）：** JDK 21.0.5 / NeoForge 21.1.259 下，构建、226 个 JSON 静态检查、137 项 required GameTest、发行包和主菜单客户端检查通过，源码／发现／完成／通过数一致；独立新建世界验证锁定功能标签、全船型查询、取消退款、待取产物和重新开工，生成六张实际截图。新增三项回归并删除两项内部旧格式测试，覆盖映射仍为 134 项（87 完整、47 部分）。军工表同步 54 个相关单元格，保留其余内容、公式、样式、筛选及冻结窗格。当前证据为 `build/shipyard-single-station/verification/final-validation.json`；本次 GameTest 使用 `build/shipyard-single-station/run-gametest`，GUI 新建临时世界，不读取内部旧三工位存档。自然生成采样未重跑，真实多人、第三方接口、完整重启／卸载和 TNT 仍保留人工范围。

**船坞筛选验证（2026-10-24 18:33，0.1.78）：** JDK 21.0.5 / NeoForge 21.1.259 下，构建、226 个 JSON 静态检查、140 项 required GameTest 和发行包检查通过，源码／发现／完成／通过数一致。独立新世界客户端验证多选、双语输入、许可范围、右键清除、草稿返回、焦点恢复与紧凑确认，生成十一张实际截图；其中六张归档至 GUI 状态目录。覆盖映射为 136 项（88 完整、48 部分）。证据为 `build/shipyard-filter/verification/final-validation.json`；GameTest 使用新目录 `build/shipyard-filter/run-gametest-final`，未运行自然采样或重复主菜单专项，其他字体、缩放与既有第三方／多人范围仍保留人工验收。

```powershell
python ../dev/1.21.1-neoforge/tools/run_acceptance.py --worldgen
python ../dev/1.21.1-neoforge/tools/setup_acceptance_helpers.py
python ../dev/1.21.1-neoforge/tools/run_acceptance.py --worldgen --client-smoke
python -m unittest discover -s tools -p 'test_run_acceptance.py' -v
```

脚本需要 Python 3.11+。每次 GameTest 校验源码数、实际发现数、完成数和 required 通过数一致，缺失摘要或空集必须失败。结果在 `build/acceptance/reports/acceptance/summary.json`、`summary.md`，映射见 `../dev/1.21.1-neoforge/tools/acceptance_coverage.json`。测试代码、模板和辅助模组不能进入发行 jar。

GameTest 世界为 `run/gametest`；自然采样为 `run/acceptance-worldgen-<执行编号>`，固定种子 20261022，按维度/坐标去重，本轮 540 个区块。仅确认采样范围内的维度隔离；未找到自然油湖，不能据此确认其密度或群系分布。受控地形的 96 次油湖生成与 64 次硝土簇采样另行报告。自然服务器仅绑定 127.0.0.1 的临时端口，采样结束正常保存关闭。

独立客户端为 `run/acceptance-client`，使用 `runAcceptanceClient`。JEI 19.64.0.455、spark 1.10.124 和依赖 MezzConfig 0.6.8（beta）已固定在锁文件；已通过主菜单加载检查。`--client-smoke` 检查图纸、核心和装备模型、双语说明、归属行、核心标题颜色及 Shift/F3+H 切换，到主菜单后自动退出，普通启动供人工操作，不自动退出。此项不代表进世界后的配方界面、光影、流体和管道验收通过。验收范围与证据见测试清单 Q 节、[核心实现方案](../docs/designs/2.1.1-舰装核心-实现方案.md#143-实现与验证记录)和[装备方案](../docs/designs/2.2-装备-初步开发方案.md#11-实现与验收记录)。

**装备物品层验证（2026-10-24 20:50，0.1.83）：** JDK21.0.5／NeoForge21.1.259下，数据生成、构建、264个JSON静态检查、156项required GameTest、发行包排除及独立主菜单客户端检查通过；实际用例数与源码一致。新增16项装备回归，覆盖耐久、损坏保留、飞机燃油、核心接入、创造栏及副炮许可；客户端检查23模型、双语和97个注册物品的归属行。4项脚本回归通过。覆盖映射152项（102完整、50部分）；两份表格的无关单元格、样式和原生结构保留，PDF未修改。证据为 `build/equipment-implementation/validation.json`，范围见装备方案第11节。GameTest使用独立新目录；实际世界外观、其他字体／缩放、工作台／砂轮界面及第三方接口仍保留人工范围，自然采样未重跑。

**移除装备国籍验证（2026-10-24 21:54，0.1.84）：** JDK21.0.5／NeoForge21.1.259下，构建、264个JSON、156项required GameTest及独立客户端检查通过；23型号双语提示不含国籍，模型和97物品归属行正常。舰船九组国籍归`domain/ship/ShipNationality`，无共用枚举、装备国籍字段或兼容入口。两份表格删除字段及校验，其他配方数值／公式／样式／筛选／冻结窗格保留；PDF未改。证据为`build/equipment-no-nationality/validation.json`；使用独立GameTest目录，客户端仅到主菜单，未运行自然生成、数据生成或船坞世界内界面专项。

**开发工厂验证（2026-10-24 22:20，0.1.90）：** JDK21.0.5／NeoForge21.1.259下，数据生成、构建、291个JSON、176项required GameTest及发行包检查通过，实际数量一致；4项验收脚本回归通过。主菜单验证21型号及2消耗品的图标、双语、98物品归属行和配置；独立新世界验证工厂事务与中英文GUI。覆盖172项（117完整、55部分）。两表参数与23配方一致，原有样式／公式／筛选／冻结窗格保留，PDF未改。证据`build/development-factory-code/validation.json`；真实多人、第三方管道、完整卸载／重启、TNT和重放、其他字体／缩放仍保留人工范围，未运行自然采样或读取玩家存档。

**开发工厂GUI样式验证（2026-10-24 22:38，0.1.91）：** 构建、291个JSON、发行包检查及独立新世界GUI交互通过，复核九张中英文实际截图。船坞源码／底图未改，138个非客户端类与0.1.90一致。证据`build/factory-gui-style/validation.json`，截图见`../docs/gui/开发工厂/`；本轮只编译176项GameTest，未运行专用GameTest服务器、主菜单专项、数据生成或自然采样，没有读取玩家存档。

**统一分类说明验证（2026-10-24 23:05，0.1.93）：** 构建、291个JSON、176项required GameTest、发行包及主菜单双语检查通过；独立新世界复核船坞、工厂和九种装备细分的实际显示。详情及边界见`build/classification-text/validation.json`，截图见`../docs/gui/分类说明/`；未运行数据生成或自然采样，未读取玩家存档。

**项目清理验证（2026-10-24 23:22，0.1.95）：** 构建、291个JSON、176项required GameTest、发行包、主菜单双语及两设施GUI回归通过；真实悬浮采集确认预留说明只出现在图纸槽，材料槽无该提示。清理说明见`../docs/guides/项目检查与清理说明.md`，报告见`build/project-hygiene/validation.json`；未运行数据生成或自然采样，未读取玩家存档。

**统一制造GUI验证（2026-10-25，0.1.96）：** 构建、291个JSON静态检查、发行包及两个独立新世界GUI专项通过，船坞34项、工厂24项交互检查成功。141个非客户端类与0.1.95一致；旧GUI整页贴图与FactoryGuiBackground已移除。截图见[统一风格归档](../docs/gui/统一风格-实现截图/README.md)，报告见`build/gui-style-20261025/validation.json`。本轮只编译既有GameTest，未运行专用GameTest服务器、数据生成或自然采样，没有读取玩家存档；其他字体／缩放和第三方界面范围仍需人工复核。

**制造GUI边框精度验证（2026-10-25，0.1.97）：** 构建、291个JSON静态检查、发行包及两个独立新世界GUI专项通过，船坞34项、工厂24项交互检查成功。边框与底纹使用1547×1016合成图，左右48逻辑像素固定取样；141个非客户端类与0.1.96一致。证据为`build/gui-frame-precision-20261025/validation.json`，实际截图仍归统一风格目录；本轮未运行专用GameTest服务器、数据生成或自然采样，没有读取玩家存档。

**制造GUI外缘框线验证（2026-10-25，0.1.98）：** 构建、291个JSON静态检查及两个独立新世界GUI专项通过，船坞34项、工厂24项。真实1280×900截图逐像素核对四边为1逻辑像素、#397FA6，标题底带直达框线内侧；141个非客户端类与0.1.97一致。证据为`build/gui-frame-lines-20261025/validation.json`和`frame-pixels.json`；实际截图归统一风格目录。未运行专用GameTest服务器、数据生成或自然采样，没有读取玩家存档。

**自动验收客户端启动验证（2026-10-25，0.1.100）：** Windows／JDK21.0.5／NeoForge21.1.259。无options文件的船坞、主菜单实例及显式开启首次引导的工厂均通过原版回调进入检查，再次启动主菜单实例不重复完成引导，旁白模式均保持0。两个全新GUI世界通过船坞34项、工厂24项检查，生成42张渲染阶段截图；资源静态检查291个JSON及4项报告防误判测试通过。156个生产类与0.1.98逐字节一致，新增启动与截图夹具未进入发行包；仅编译176项GameTest，未运行专用GameTest服务器或读取玩家存档。报告为`build/client-startup-20261025/validation.json`。

**统一日志验证（2026-10-25 16:20，0.1.100）：** JDK21.0.5／NeoForge21.1.259，构建、291个JSON、181项required GameTest及发行包检查通过；新增5项日志回归。独立客户端通过主菜单资源检查，配置文件监听实测关闭／开启／关闭均生效。177项覆盖映射中122项完整、55项部分；Java直接控制台输出仅位于`logging/ModLog`。证据见`build/logging-20261025/validation.json`，未读取玩家存档或运行自然采样／数据生成，原有人工范围保持。

**目录重构验证（2026-10-25 16:32，0.1.100）：** 迁移16个类、拆出2个provider；112个生产源码包路径及验收引用已核对，其余原有类体和两份provider规则保持一致。构建、数据生成、291个JSON、181项required GameTest、发行包及两设施新世界GUI检查通过（船坞34项、工厂24项）；29个生成资源和发行包非class资源逐文件哈希与重构前一致，无旧路径class或转发别名。证据见`build/package-layout-20261025/validation.json`；未读取玩家存档，功能及版本计数不变。

**无法采集拆除修复（2026-10-25 23:18，0.1.101）：** JDK21／NeoForge21.1.259下，构建、291个JSON静态检查、185项required GameTest及发行包检查通过，源码／发现／完成／通过数一致；新增船坞与开发工厂各2项拆除回归，覆盖空手不掉设施并散落一次、石镐保留缓存。证据为`build/break-without-tool-20261025/reports/acceptance/summary.json`；未运行客户端、数据生成或自然采样，没有读取玩家存档，真实世界破坏交互仍属人工范围。

**弹药生产线验证（2026-10-26，0.1.103）：** JDK21.0.5／NeoForge21.1.259下，数据生成、构建、316个JSON、217项required GameTest和发行包检查通过，源码／发现／完成／通过数一致；其中生产线新增27项。三个独立新世界通过生产线22项、船坞36项、开发工厂26项GUI检查，主菜单检查104个注册物品与模型／双语资源，生产线九张实际截图归档。覆盖映射206项（139完整、67部分），AL中12项完整、12项部分；军工表81个相关值更新，既有2169个有值单元格的无关内容、样式、公式、筛选和冻结窗格保留，42个未改原生压缩项逐字节一致。证据为`build/ammunition-production-line/validation.json`，范围见生产线方案第12节；PDF及原背景未改，没有读取玩家存档或独立自然采样。真实多人、第三方管道、完整重启／卸载、实际数据包重载、TNT及其他字体／缩放仍保留人工验证；本轮未加载JEI或spark。

**弹药界面显示修正（2026-10-26，0.1.104）：** 默认构建、316个JSON、生产线27项／工厂26项／船坞36项GUI检查通过，像素检查确认分隔线和数量居中。168个非客户端class与0.1.103一致；仅编译217项GameTest，未运行专用服务器或数据生成。40个相关表格文本及9张预览同步，既有样式、无关值／数值、公式、表头对应的原生列名、筛选和冻结保留；实际截图更新，PDF和共用背景未改。证据为`build/ammunition-gui-refinement-20261026/validation.json`，产物`build/libs/piranport-0.1.104.jar`，其他人工范围继续保留。

按变更范围分级验证（L1 / L2 / L3）：

- **L1（小修 / 单点调整 / 数值文案微调）**：`verify_resources.py` + 外置单测/ArchUnit + `compileGameTestJava`（`.\gradlew.bat -PwithLocalTests=true test compileGameTestJava`，按需加跑单组 GameTest，免全量 `run_acceptance.py`）。
- **L2（常规特性 / 中小型模块）**：L1 + 1 次 `run_acceptance.py --offline`（含全量 GameTest 与发行包纯净排除）；**仅改动贴图/模型/语言/GUI/HUD/物品注册时追加 `--client-smoke`**。
- **L3（里程碑 / 涉自定义维度、群系、噪声、结构、传送门或自然刷新）**：L2 + `--worldgen`（MC 1.21.1 原版 `GameTestServer` 忽略 `datapackDimensions()`，自定义维度真实世界行为必须靠 `--worldgen` 真实 DedicatedServer 覆盖）+ 最终 `.\gradlew.bat clean build` 核对纯净发行包。
- **无关随机抖动复验**：与本轮改动完全无关的历史随机种子偶发失败 GameTest（如硝土洞穴随机坐标采样），须先核对改动范围并独立复跑确认非回归，记录备查即可通过，不因无关抖动阻断整轮验收，但不得掩盖真实回归。
- 资源/标签/配方：静态脚本；涉及 provider 时运行数据生成并核对输出。
- Java 行为：构建；有可用用例时运行相关游戏回归。桶逻辑重点覆盖空保存、放置、兼容性、缓存、模拟、拆除守恒及当前格式保存恢复，油湖重点覆盖预检原子性和密封。
- 文档：检查链接、命令与实现一致；对策划书使用原始哈希确认未改动，不为更新日志重写 PDF。
- 声称测试通过时注明日期、环境、范围；只运行编译不得宣称行为通过，未运行的人工项保持待验收。
- 自动启动检查和GUI验收共用`src/gameTest/.../client/AcceptanceClientStartup`，首次旁白引导通过原版`onClose`完成，不强制替换主菜单或改写旁白模式。仅在显式自动检查开关启用时调用，普通客户端保留原版引导；截图请求由`UiTooltipCapture`在`ScreenEvent.Render.Pre`使用模拟坐标完成，完成前保留当前界面，不在tick阶段重绘或每tick定位真实鼠标。新增自动客户端入口沿用此约定，测试夹具不得进入发行包。

**弹药右栏调整验证（2026-10-26，0.1.105）：** 默认构建、316个JSON及27项新世界GUI检查通过，真实悬浮文本不再包含单位说明，槽位与点击坐标同步。复核顶部提示的完整显示、居中与颜色，更新九张实际截图和九张预览；军工表4个相关单元格同步，保留样式、公式、筛选及冻结。除菜单坐标外，非客户端class与0.1.104一致；仅编译217项GameTest，未运行专用服务器、其他设施GUI或数据生成。PDF与背景哈希未变，未读取玩家存档。证据为`build/ammunition-right-column-20261026/validation.json`，产物`build/libs/piranport-0.1.105.jar`。

**硝土采集与制造筛选验证（2026-10-26，0.1.108）：** 默认构建、数据生成、316个JSON和219项required GameTest通过，源码／发现／完成／通过数一致；新增掉落及舰种交集／持久化两项检查。独立新世界通过船坞39项、开发工厂27项GUI检查，实际悬浮验证草稿摘要及英文长舰种全名，截图见`../docs/gui/制造搜索筛选-0.1.108/`。覆盖207项（140完整、67部分）；两份参数表只更新3个相关值，其余样式、公式、筛选和冻结保留，PDF及共用背景哈希未变。报告`build/mining-search-20261026/validation.json`，产物`build/libs/piranport-0.1.108.jar`；未读取玩家存档，真实多人、其他字体／缩放和第三方接口仍保留人工范围。

**船坞舰种联动验证（2026-10-26，0.1.110）：** 默认构建、316个JSON及64项独立新世界GUI检查通过，覆盖三组双向联动、部分跨组选择、重开恢复、实际网络提交、九列对齐与英文缩写／悬浮。全部非客户端class及开发工厂客户端类与0.1.108逐字节一致；仅编译219项GameTest，未运行专用服务器、其他设施GUI或数据生成。军工表只更新船坞参数E33，原有2169个有值单元格的无关内容、样式、公式、筛选及冻结保留，PDF与背景哈希未变。截图见`../docs/gui/船坞舰种联动-0.1.110/`，报告`build/shipyard-class-coupling-20261026/validation.json`，产物`build/libs/piranport-0.1.110.jar`；未读取玩家存档，其他字体／缩放和既有多人／第三方人工范围保留。

**核心舰级说明验证（2026-10-26，0.1.112）：** 默认构建、316个JSON、219项required GameTest和主菜单双语客户端检查通过，源码／发现／完成／通过数一致。客户端覆盖十舰独立舰级说明、默认舰名、改名标题、Shift分类与熟练度、F3+H和104物品归属行。发行包仅`RiggingTooltips.class`发生生产类变化，其余生产类与0.1.110逐字节一致，身份、舰船定义、组件及Codec没有变化；20个语言键与逐舰来源表一致，既有语言值全部保留。核心参数表仅更新物品与规则C32，保留545个原有有值单元格的无关内容、样式、公式、筛选与冻结；PDF及背景哈希未变。报告`build/rigging-class-lines-20261026/validation.json`，产物`build/libs/piranport-0.1.112.jar`。没有读取玩家存档，未运行数据生成、世界内GUI或自然采样，其他字体／缩放与既有多人／第三方人工范围保留。

**制造设施模型与配色验证（2026-11-01 01:39，0.1.128）：** 默认构建、324个JSON、234项required GameTest、独立客户端11项检查和发行包核对通过，4项验收脚本回归通过。新增AL25核对生产线四向模型、碰撞和选中框；覆盖212项（143完整、69部分）。证据`build/manufacturing-family-20261101/validation.json`，预览与原生源文件归`../docs/art/`。

**装备贴图重绘验证（2026-11-01 02:41，0.1.129）：** 23张32×32 RGBA图与原生网格逐像素一致，每图4–12色、透明度仅0／255；Aseprite机械检查、324个JSON、独立客户端11项及默认构建通过。独立评审7.5/10，无阻塞项。同版本JAR只更改23张PNG，生产Java类、物品模型和版本元数据保持；234项GameTest沿用0.1.128基线。证据`build/equipment-native32-20261101/validation.json`。

**主炮工厂预览验证（2026-11-01 04:26，0.1.130）：** 五种主炮预览直接使用舰R原始131×131 PNG，原图、运行资源及发行包逐字节一致；独立客户端27项检查、324个JSON静态检查及默认构建通过。实际截图覆盖五种切换、透明背景、其他装备回退和854×480窗口；96×48窗格内使用80×34内容区，四周保留缩进。五张32×32物品图保持第九轮定稿，发行包不含外置测试及美术源文件。证据见`../docs/art/equipment-hd-previews-20261101/reports/integration-validation.json`，234项GameTest沿用0.1.128业务基线。

**鱼雷、深弹、导弹贴图与预览接入验证（2026-11-01 17:24，0.1.131）：** 五张物品图与第十二轮定稿、十张原图与运行资源及JAR逐字节一致；默认构建、324项JSON和独立客户端47项检查通过。截图覆盖十种预览、透明背景、回退及854×480窗口；客户端之外的生产类与0.1.130一致，未运行专用GameTest服务器。报告见`../docs/art/launchers-planar-20261101-draft/reports/runtime-integration.json`。

**重复代码收尾验证（2026-11-14 01:33，0.1.134）：** 三个物品流体处理器提取`item/DynamicFluidItemHandler`；装备许可直接引用装备类别并删除各15个重复许可语言键，开发工厂改用`BlueprintType.forCategory`；设施方块属性、掉落表、蓝图登录补扫及快修／损管ID去重，`FactoryEntry`堆叠上限读取注册物品。数据生成后35个生成资源逐文件不变；默认构建、324个JSON、235项required GameTest、主菜单客户端11项、540区块自然采样、4项脚本回归及船坞64项、开发工厂27项、生产线29项GUI检查通过。纯结构调整不计项。证据`build/followup-20261114/`；未读取玩家存档。

**制造设施基类合并验证（2026-11-14 01:11，0.1.134）：** 船坞与开发工厂的方块、方块实体、任务、浏览状态、菜单、网络载荷、界面及筛选弹窗合并为共用基类，三台设施共用朝向与轮廓碰撞基类；生产源码由8609行减至7804行，存档字段、菜单动作格式、语言键和界面坐标不变。默认构建、324个JSON、235项required GameTest、主菜单客户端11项及独立新世界船坞64项、开发工厂27项、生产线29项GUI检查通过，窗口内截图与合并前一致。纯结构调整不计项。证据`build/merge-20261114/`；未运行数据生成或自然采样，未读取玩家存档。

**燃料桶重连修复验证（2026-11-14 00:12，0.1.134）：** 默认构建、324个JSON、235项required GameTest、主菜单客户端11项检查及发行包核对通过，实际用例数一致。新增拆除伙伴后及时重连回归，修复前实测失败；覆盖映射仍为213项（143完整、70部分），J11追加该用例。证据`build/barrel-tick-20261114/reports/acceptance/summary.json`；未运行数据生成、自然采样或设施GUI，未读取玩家存档。

**冗余清理验证（2026-11-13 23:46，0.1.133）：** 默认构建、324个JSON、234项required GameTest及发行包检查通过，实际用例数一致；独立新世界通过船坞64项、开发工厂27项、生产线29项GUI检查。生产线新增英文滑条左侧点击回归，旧点击范围下实测失败。数据生成后35个生成资源逐文件不变；完整验收含主菜单客户端11项检查与540区块自然采样，4项脚本回归通过。证据`build/cleanup-20261113/`及`build/cleanup-20261113-full/reports/acceptance/summary.json`；未读取玩家存档，既有人工范围保留。

**副炮、飞机贴图与预览接入验证（2026-11-01 19:11，0.1.132）：** 五张32×32物品图与第十八轮定稿、十五张原图与运行资源及JAR逐字节一致；默认构建、324项JSON和独立客户端71项检查通过。20张截图覆盖全部型号、透明背景、回退及854×480窗口，鬼怪512×512原图按独立尺寸取样。发行包仅修改预览映射类、五张物品图及版本元数据，新增五套原图资源；未运行专用GameTest服务器。报告见`../docs/art/aircraft-secondary-native32-20261101-draft/reports/runtime-integration.json`。

**后勤基线验证（2026-11-22 23:48，0.1.134）：** 默认构建、324项JSON、235项required GameTest、开发工厂预览34项检查通过。独立客户端保存27张截图，覆盖23个条目及854×480小窗口。发行包不含原15张高清图、配套采样元数据、旧预览类或测试夹具。证据`build/baseline-0.1.134-20261122/baseline-verification.json`。

## 8. 已知未完成项与后续方向

- 有效测试源码和模板必须完整保留；明确废弃的内部旧格式迁移用例可删除，同时清理覆盖映射并保留历史报告。新增/修改用例同步映射，执行并核对实际数量，不能沿用旧报告。
- 9张材料及油桶物品图与5张矿物／储存方块图已替换首版；两种油桶已采用原版水桶样式，四张流体图已采用原版水动画及油色，源文件和规则见`../docs/art/`。燃料桶已接入[第三版外观与动态液位](../docs/art/fuel-barrel-20261031-runtime/README.md)，横放侧面标记朝上、双桶共用竖向视窗且液位沿世界Y轴由下向上；食物等其余正式贴图仍待替换。A5 矿物模型与贴图基础验收已通过，四种流体状态、纹理、tint及显卡图集动画已有独立客户端检查；独立新世界已拍摄亮色底池、瀑布及水面浮油，126格水保留。第三方光影、主观外观与全部食物专项仍按清单人工验收。
- 真实第三方流体管道、跨区块单侧卸载/重启/重载、真实 TNT 掉落仍需手工验证。
- 核心的世界内真实铁砧、环境与外观、完整重启/跨维度及第三方容器兼容仍待人工验收；舰装渲染与模型架构已于 `0.2.3` 实现并通过实机验收，火炮战斗、熟练度增长与收益尚未实现。
- 舰装渲染中，变身禁乘船（含船上变身脱离与动作栏提示）由服务端裁定，客户端不取消乘客包；游泳时仅航空器类甲板挂件在父空间做水平朝向补偿并保留枢轴位置，非游泳姿态与普通武器不受影响；设备槽（含副炮）暂不渲染。
- 舰装渲染骨架候选由本地相机对应的玩家绘制第一人称侧翼，沿实际左／右舷探测碰撞后裁剪整棵侧翼；资源配置的隐方块不影响子骨。舰名覆写从实际舰种和船型继承，烘焙重载替换世界与预览动画缓存；无本体资产时保留原版玩家渲染。详见[舰装渲染骨架强化与扩展契约](../docs/designs/2.1.3.3b-舰装渲染骨架强化与扩展契约-实现方案.md)。
- 食物设计特殊效果未完成，烹饪及其他大系统仍按路线推进。
- 制造界面共用`text/SearchText`与`text/ManufacturingText`；不恢复重复搜索／格式化方法或多工位槽位激活检查。清理临时文件保留报告、截图、原始美术资料和JAR，保持默认构建输出、Gradle缓存与`run/`玩家数据。
- 当前为内部测试，不支持内部旧版本存档迁移；结构或字段变化后使用新测试存档。配置降容守恒、数据包有效性和第三方接口兼容属于当前行为，继续保留；油湖修正不重绘已生成区块。
- 当前拆包已按职责划分。后续若燃料桶继续增长，可在有具体需求和守恒回归支撑时提取配对/流体分配逻辑；不要为结构整齐而改变存档格式或引入过早的多模块拆分。

开始新任务时先核对实际文件、Git 差异和相关文档；本文是状态快照，不替代代码与用户的最新指令。

## 9. 版本号递增规则

- 当前版本为 `0.1.134`，累计95项功能实现 + 39项bug修复。2026-10-22 的 41 项历史基线保留于[开发日志：功能/修复累计与版本基线](../docs/开发日志.md#version-baseline-20261022)；[验收与测试工具](../docs/开发日志.md#acceptance-automation-20261022)新增 3 项工具，末段为 42–44；[蓝图模块](../docs/开发日志.md#blueprints-20261023)新增四项，末段为 45–48；[合并单张产出](../docs/开发日志.md#blueprint-single-merge-20261023)规则调整为 F32 / 末段 49；[燃料桶配置](../docs/开发日志.md#fuel-barrel-config-20261023)新增容量配置与默认降容 F33 / 末段 50、放置连接策略配置 F34 / 末段 51；[配置本地化](../docs/开发日志.md#config-localization-20261023)修复配置名称与说明的本地化缺失，计 B18 / 末段 52；[蓝图许可调整](../docs/开发日志.md#blueprint-types-20261023)移除船型计 F35 / 末段 53、导弹武器名称调整计 F36 / 末段 54。[舰装核心](../docs/开发日志.md#rigging-core-20261024)新增 F37–F43，末段为 55–61；[核心悬浮显示](../docs/开发日志.md#rigging-tooltips-20261024)新增 F44–F45，末段为 62–63；[通用物品归属行](../docs/开发日志.md#mod-tooltip-footer-20261024)计 F46 / 末段 64；[原版归属行规则修正](../docs/开发日志.md#native-tooltip-order-20261024)计 B19 / 末段 65；[船坞](../docs/开发日志.md#shipyard-20261024)新增 F47–F52，末段为 66–71；[单工位调整](../docs/开发日志.md#shipyard-single-station-20261024)新增 F53–F54 和 B20–B21，末段为 72–75；[船坞筛选](../docs/开发日志.md#shipyard-filter-20261024)新增 F55–F57，末段为 76–78。[装备物品层](../docs/开发日志.md#equipment-20261024)新增F58–F62，末段79–83；[移除装备国籍](../docs/开发日志.md#equipment-no-nationality-20261024)新增F63，末段84；[开发工厂](../docs/开发日志.md#development-factory-20261024)新增F64–F69，末段85–90；[工厂GUI样式对齐](../docs/开发日志.md#factory-gui-style-20261024)计B22，末段91；[统一分类说明](../docs/开发日志.md#classification-text-20261024)新增F70–F71，末段92–93；[旧规则残留修正](../docs/开发日志.md#project-hygiene-20261024)计B23–B24，末段94–95；[统一GUI风格](../docs/开发日志.md#manufacturing-gui-style-20261025)新增F72，末段96；[边框精度修正](../docs/开发日志.md#gui-frame-precision-20261025)计B25，末段97；[外缘框线修正](../docs/开发日志.md#gui-frame-lines-20261025)计B26，末段98；[自动验收启动修复](../docs/开发日志.md#client-startup-20261025)计1项修复，末段99；[统一日志](../docs/开发日志.md#logging-20261025)新增1项功能，末段100；[无法采集拆除修复](../docs/开发日志.md#break-without-tool-20261025)计1项修复，末段101；[八弹种物品](../docs/开发日志.md#ammunition-items-20261026)新增1项功能，末段102；[弹药生产线](../docs/开发日志.md#ammunition-factory-20261026)新增1项功能，末段103；[弹药界面显示修正](../docs/开发日志.md#ammunition-gui-units-20261026)计1项修复，末段104；[弹药右栏提示与布局](../docs/开发日志.md#ammunition-auto-convert-20261026)计1项修复，末段105；[硝土采集与制造筛选](../docs/开发日志.md#mining-manufacturing-search-20261026)新增2项功能、修复1项问题，末段106–108；同节追加舰种单行缩写排布及船型／舰种双向联动，计1项显示修正与1项功能，末段109–110；[核心舰级说明](../docs/开发日志.md#rigging-class-lines-20261026)新增1项展示功能，末段111；[材料贴图](../docs/开发日志.md#material-item-textures-20261030)计1项美术功能，末段112；[矿物方块](../docs/开发日志.md#mineral-block-textures-20261030)首版及矾土块连续修订计末段113，硝土块连续修订计末段114；油品水面流动计末段115；柴油配色、原版水动画与桶图分别计末段116–118；原油透明度修正计末段119；燃料桶外观与动态液位分别计末段120–121；连接内衬接缝与固定比例UV裁剪分别计末段122–123；[蓝图贴图](../docs/开发日志.md#blueprint-art-20261031)首版及连续细调统一计末段124；[船坞模型与轮廓](../docs/开发日志.md#shipyard-model-runtime-20261031)计1项接入功能，末段125。[开发工厂模型与轮廓](../docs/开发日志.md#development-factory-model-runtime-20261101)计1项接入功能，末段126。[船坞横档样式统一](../docs/开发日志.md#shipyard-beam-style-20261101)计1项美术调整，末段127。[弹药生产线模型与设施配色](../docs/开发日志.md#manufacturing-family-20261101)计1项模型与美术接入功能，末段128。[装备与消耗品贴图重绘](../docs/开发日志.md#equipment-art-20261101)计1项美术替换，末段129；同节追加开发工厂高清预览功能，末段130；两类鱼雷、深弹及两类导弹五图实装和对应原图预览扩充作为一组美术接入，末段131；副炮与四种飞机五图实装和对应原图预览扩充作为下一组美术接入，末段132；[冗余清理与生产线滑条修复](../docs/开发日志.md#cleanup-20261113)中英文滑条点击范围计1项修复，末段133；同节燃料桶拆除后重连延迟计1项修复，末段134，其余结构清理不计项。旧0.1.112–0.1.144的完整对应见[美术版本合并说明](../docs/guides/美术连续修订版本合并说明.md)。
- **每完成一项独立功能实现或独立 bug 修复，末段版本号加1；同一素材的连续美术修改适用下述合并规则。** 原图隔离与预览资源收口合入`0.1.134`基线。下一项独立交付为`0.1.135`。
- **同一美术素材的相邻连续修改只升版一次。** 首次交付计一项，紧接着调整颜色、轮廓、位置、尺寸、明暗、透明度或像素细节，沿用该版本，不按对话轮次、重绘、保存、预览或构建次数重复递增，也不再分别计为bug修复。23项装备图及五种主炮32×32修订归`0.1.129`；开发工厂高清预览为独立功能`0.1.130`，首批五图的连续细调沿用该版本；随后五张鱼雷、深弹、导弹图实装及原图预览扩充统一计`0.1.131`；副炮与四种飞机五图实装及原图预览扩充统一计`0.1.132`。
- 同批首版素材与其紧接、改动对象交叠的修订可合并；切换到没有共同改动对象的素材，或插入独立功能／代码修复后，结束该连续段。新增动画接入、动态液位及实际流动、连接几何、运行时UV算法修复继续独立计数，不能因共用贴图而合并。
- **2026-10-31美术合并基线**：原`0.1.144`归并为`0.1.124`，取消20次重复美术递增；累计87项功能、37项修复。0.1.111及之前的计数保持原样。规则与全量对应见[合并说明](../docs/guides/美术连续修订版本合并说明.md)和[机器清单](../docs/art/art-version-merge-20261031.json)。
- 历史构建、验收报告、JAR文件名、修订目录和素材引用保留当时的原版本标签，当前版本字段与交付计数采用新基线。历史美术脚本中的旧版本常量不得作为当前升版依据。
- **首位和中段版本号不自动更新；只有用户明确要求时才修改。** 末段达到 9、99 等值时继续自然增加，不向前进位。
- 文档、策划书、xlsx 说明、注释、纯格式调整、测试执行、仅新增回归用例、版本同步本身不单独计项；未完成或仅计划的功能不计。可运行开发工具的实际新能力属于功能实现。
- 按可独立描述和验证的交付项计数：同一缺陷涉及多处代码/资源只计一次；同批同类内容不按物品、配方、贴图或注册 ID 数量拆分。既有功能与后来独立修复可分别记历史交付，不能将同一次修复换名重复计项。
- 每项完成后更新 `gradle.properties` 的 `mod_version` 和 `src/main/resources/META-INF/neoforge.mods.toml` 的模组 `version`，二者必须相等；同步本文、README 的当前版本/产物及开发日志。不要改动 Minecraft、NeoForge、Gradle 等依赖版本来代替模组升版。
- 开发日志记录功能/缺陷描述及对应末段值；同模块且与最新一节在同一天或相隔不超过1天的内容，直接改写、追加到该节，其他情况才在状态摘要之后插入新条目。仅在验收不通过时补充失败内容；除本次明确调整的美术合并基线外，已确认的历史计数保留，不在后续任务中反复按新的粒度重算，也不因纯文档工作额外递增。
- 用户后续若明确调整计数或版本策略，以最新要求为准，并记录新的基线；不要自行重置末段或改变首位/中段。

## 10. 开发日志写作规范

- 日志开头保留简要的当前开发状态摘要，不参与历史排序。日志不使用章节编号；“当前开发截面状态”和含日期的条目统一使用无编号三级标题（`###`），其他必要的小标题用加粗正文表示，新增记录无需修改后文。
- 每条历史记录以 `### YYYY-MM-DD HH:mm｜条目概括` 开头，使用北京时间（UTC+08:00）、24 小时制，精确到分钟；按时间和同一分钟内的轮次倒序排列。先检查最新一节是否可合并，仅按需更新摘要和当前条目，不重新编号或修改无关历史。
- **同模块连续记录合并**：后续完成内容与最新一节属于同一模块，且完成时间在同一天或相隔不超过1天时，不新加一节，直接改写、追加到原有最新一节。标题时间更新为该模块最新可核实的完成时间，概括最终行为并汇总原有功能／修复数量和版本范围，保留全部固定锚点；不同模块或超过上述时间范围时，才在状态摘要之后新增一节。不因合并改变已确认的交付计数或递增版本号。
- 时间从实际完成记录、验证日志或关联提交核实。合并记录采用该轮可核实的完成时间；没有独立时间证据的旧内容可并入同轮记录，不补造分钟。
- 历史条目的时间、版本和交付计数保持原义；引用使用固定锚点，移动或合并条目时保留锚点，不依赖章节编号。
- **段落长度与最终结果**：每个换行分隔的非空段落不超过120字，按段落而非标题章节计；同段内先实现、后修改的内容只保留最终结果，删除被覆盖的初版行为和反复调整过程。新增、合并及整理日志均遵守此长期约定。
- **简洁记录**：概括功能、缺陷及重要规则差异，再用一句说明阶段功能／修复数量、版本范围并链接详细文档；复杂阶段按主题分段。不逐项列出交付编号、编号对照表或中间版本流水，只保留必要的汇总计数。
- 使用直接、客观的事实陈述，概括交付内容、项目缺陷及重要实施校正。功能不展开实现细节、参数、代码路径或逐条操作过程，具体内容引用实现方案、修复说明和表格。省略指令来源、对话过程和执行者叙述，不使用“用户要求”“按要求”“根据反馈”“应请求”“本次任务”等引导语。
- 记录项目实际功能实现、项目自身 bug 修复和重要实施校正；同一阶段的连续条目可合并精简，保留交付计数、最终行为及重要规则差异。
- 不记录开发环境故障及维护，包括本地只读/权限/占用导致的构建失败、存档文件属性、IDE/命令执行器/WebSocket 异常、网络或认证服务问题。这些不属于项目 bug。
- 不记录文档编辑活动，包括 Markdown、README、AGENTS、PDF、xlsx 的创建、修改、恢复、格式调整、同步，以及文档链接或排版校验。纯文档工作不新增开发日志条目，日志自身的清理和规范维护也不记入日志。
- 仅在验收不通过时记录失败内容、影响及简要证据；不记录通过结果、未执行、部分覆盖或待验收项，也不为正常验证单独增加条目。完整验证记录放在测试清单、实现方案和报告中。
- 合并日志不重新计算已确认的交付项；验收状态和覆盖范围仍以测试清单及报告为准，不因日志精简而改变。
- 写作规范保存在本文；开发日志只承载功能交付、缺陷修复、重要实施校正及必要的验收失败记录。纯文档修改不递增版本号。
