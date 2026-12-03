# cyan_potion MCP

可复用的 Java 17 自动化模块。游戏实现 `AutomationTarget`，在持有游戏状态／图形上下文的线程逐帧调用 `AutomationBridge.drain()`，即可接入命令、状态、截图与事件读取。

独立 `McpServer` 进程通过 stdio 提供 MCP，游戏日志不会写入该进程的协议输出。当前明确支持 MCP `2025-11-25` 握手协议；不宣称实现后续协议版本。传输遵循 [MCP stdio 规范](https://modelcontextprotocol.io/specification/2025-11-25/basic/transports)。

命令行适配器直接生成 UTF-8 JSON，每次运行复用一份 64 KiB 输出缓冲，在每条响应的换行处刷新。管道写入失败后结束请求循环。

## 工具

| 工具 | 用途 |
| --- | --- |
| `engine_status` | 当前游戏状态、运行模式与界面状态 |
| `engine_commands` | 当前游戏支持的命令及参数 schema |
| `engine_command` | 在游戏线程执行命令 |
| `engine_screenshot` | 返回 PNG 图像内容 |
| `engine_events` | 最近 256 次命令及结果，可按 sequence 增量读取 |

游戏线程按队列顺序执行游戏命令和截图取帧。游戏可以通过 `AutomationTarget.prepareScreenshot()` 读回当前帧并交出独立的像素快照。HTTP 工作线程调用 `PreparedScreenshot.encodePng()`，编码期间游戏线程可以处理后续命令。调用 `drainAfterDraw` 时，同一次帧末处理里的连续截图请求共享取帧和 PNG 编码，各自返回响应。同一帧的取景错误、编码结果或编码错误由这一批请求共享，下一帧可以重新取景。原生快照在拥有图形上下文的线程读回，无窗口快照来自离屏画面。只实现 `screenshot()` 的游戏继续在游戏线程生成 PNG，桥接复制该结果后交由 HTTP 工作线程发送。

《英雄道途末》和《余烬堤》的原生场景使用 `drainBeforeDraw()` 处理截图之前的请求，在所有组件绘制完成后调用 `drainAfterDraw()` 读取当前帧。截图后的命令仍在队列中。截图结果的 `_meta["com.xenoamess.cyan-potion/frame"]` 提供 `presentationFrame` 和 `gameStep`。最小化时仍能读取状态和执行操作，截图会报告帧缓冲区不可用。

桥接在发送截图前检查 PNG 签名、首个 `IHDR` 块头和末尾的 `IEND` 块。边界缺失或不匹配时，`engine_screenshot` 返回工具错误。回环 HTTP 默认在声明 `Content-Length` 后流式发送含 Base64 的 JSON。明确请求 `Accept: image/png` 时，桥接发送原始 PNG，并在有帧信息时通过 `Cyan-Potion-Presentation-Frame` 和 `Cyan-Potion-Game-Step` 返回帧号。MCP 适配器请求原始 PNG，在写入 stdio 响应时进行 Base64 编码。适配器也可读取旧桥接返回的 JSON，并对解码后的截图核对相同的 PNG 边界。截图容量限制覆盖取帧、编码和发送阶段。

`engine_screenshot` 的排队和取帧共享 20 秒时限，回环 HTTP 等待 40 秒，仓库的 stdio 客户端等待 50 秒，给 PNG 编码和跨进程交付留出时间。桥接为普通命令保留 10 秒排队和执行时限，stdio 适配器等待其他 HTTP 响应的时限为 12 秒。游戏线程在准备绘制或执行前检查排队请求的截止时间，并跳过已经过期的请求。适配器的 HTTP 时限覆盖收到完整正文，超时会取消本次接收并继续处理后续请求。已开始的命令响应超时时按结果未知处理。

截图超时会区分排队未开始、已分配到当前绘制并等待帧末取景、以及正在游戏线程上取帧。后两种情况会在游戏日志中记录此前的排队时长、本阶段时长和仍在工作的游戏线程调用栈。绘制期间到达的截图在队列前方只有截图时加入当前帧。队列前方还有其他操作时，请求继续等待。尚未开始取帧的超时请求会从队列取消。

状态和命令结果的 JSON 树在游戏线程生成快照，HTTP 工作者据此编码。命令的直接响应与事件记录使用同一份结果快照。事件列表与下一命令请求号在游戏线程同时取样。Java stdio 保留状态、命令和事件中十进制数值的精度。MCP 命令事件保留客户端提交的参数。

`engine_events` 的序号在每个游戏会话内递增。轮询时将游标与工具结果的 `_meta["com.xenoamess.cyan-potion/eventStreamId"]` 一起保存。标记变化后省略 `after` 或传入 `0`，从当前会话重新读取。空数组也会携带当前标记。连接早期版本的游戏桥时，该标记可能缺失。

客户端游标落后于事件历史时，`_meta["com.xenoamess.cyan-potion/firstRetainedEvent"]` 给出最早仍可读取的事件。在发送需要安全重试的命令前，从 `engine_events` 取得会话标记和 `_meta["com.xenoamess.cyan-potion/nextRequestSequence"]`，将它们作为 `engine_command.requestId` 的 `streamId` 和 `sequence`。Node 用 `client.command(name, args, requestId)` 传递同一对象。收到超时或断连时，使用原请求号及参数重试。完成过的命令会返回已存的结果，已过期的回执和旧会话请求会被拒绝。成功事件附带该请求号。

使用请求号的调用方按会话顺序发送。多个写入方共享同一序列，发现冲突时先读状态和事件，再领取下一号。桥保留最近 256 条命令回执。事件序号和命令请求号分别递增。

游戏可以从其他线程通过 `AutomationBridge.record()` 登记已经完成的本地命令。提交的参数和结果在调用期间须保持稳定，桥接会复制它们。记录与游戏线程登记的 MCP 命令共用同一个事件序列。

本地桥只监听 `127.0.0.1`，每次启动生成随机令牌，写入目标游戏的 `target/automation-session.json`。会话文件不应进入 Git。请求须使用该令牌；不接收浏览器 Origin。队列有数量上限。请求超时时取消尚未交给引擎线程的任务。已交接的任务继续执行，重试前可通过 `engine_status` 和 `engine_events` 查询结果。

桥同时接受最多两个截图作业，超额请求会收到容量错误。回环 HTTP 成功响应的 `Cyan-Potion-Queue-Nanos` 和 `Cyan-Potion-Execution-Nanos` 分别记录排队与游戏线程执行耗时，PNG 编码与 HTTP 响应写入在游戏线程之外运行。

共享取景时，后续请求的执行耗时包含从该请求进入队列后实际等待的取景时间。如果共享取景在该请求进入队列前已经完成，则按该请求自身的排队与处理时间计量。

成功的截图响应还会带上 `Cyan-Potion-PNG-Encoding-Nanos`，记录工作线程编码 PNG 及检查格式的耗时。取帧开始后触及超时会先写入引擎日志，包括排队时长、准备时长及仍在准备时的线程栈，再发送超时响应。等待共享取景的请求在超时时会报告共享取景阶段。

stdio 适配器接收带长度的原始 PNG 时保留 HTTP 缓冲分段。收到完整响应并校验 PNG 边界后，适配器分段写出 Base64，省去合并整张图的字节数组。

仓库的 Node 客户端收到 LF 或 CRLF 后才解析该条 UTF-8 回复。适配器写到半条就关闭 stdout 时，客户端拒绝待处理请求。尚未收到完整回复的游戏命令保留结果未知提示，调用方可查询 `engine_status` 或 `engine_events` 确认。

Java 适配器在 stdin 收到 LF 或 CRLF 后才处理该条请求。stdin 关闭时会丢弃仍缺换行的尾段，其中的命令不会执行。

原生 MCP 验收可用 `-DcyanPotion.window.disableDesktopInput=true` 隔离桌面键鼠，在真实窗口中通过 MCP 发送输入、读取状态和截图。《英雄道途末》的原生冒烟使用此选项。 [原生窗口输入](../base/README.md#desktop-input-in-native-automation)

Node 客户端等待命令响应超过 20 秒，或等待期间连接失败时，会提示结果未知。通过可用连接查询状态或事件，确认命令结果后再决定是否重试。

程序化调用可以用 `EngineMcpClient.toolJson(name, argumentsJson)` 传入完整的工具参数 JSON，保留大整数和精确小数。例如 `client.toolJson('engine_events', '{"after":9223372036854775807}')`。调用返回普通 MCP 工具结果。读取精确数值时可使用结果的文本内容。

Node 的 `EngineMcpClient.screenshot(path)` 使用调用时的工作目录来解析相对路径，完整写入后再从同目录发布，成功时返回传入的路径字符串。Windows 读者临时占用文件时会短暂重试。若文件持续被占用，调用返回文件系统错误，原 PNG 仍可读。持续持有截图的消费者可使用 `client.screenshotToDirectory(directory)`。该方法每次返回一个新 PNG 的绝对路径。

Node 命令行将成功的工具结果写到标准输出。工具调用或结果写入失败时，将诊断写到标准错误并返回退出码 `1`。若游戏命令已经成功执行而结果写入失败，诊断会说明命令已完成。

会话文件应包含一个完整的 JSON 对象，可以有尾随空白。会话文件缺失、内容不是完整的 JSON 对象或无法建立与本地游戏的连接时，工具错误会列出使用的会话文件。可以启动游戏或选择它当前发布的文件。游戏在相同路径发布会话后，原 stdio 连接可继续调用。

游戏和演示的冒烟脚本使用同一个启动等待逻辑，时限从 MCP 握手覆盖到第一次状态查询。引擎进程在任何阶段退出时立即记录信号或退出码。超时会报告握手或工具发现仍在等待、会话文件仍缺失，或会话已发布但状态不可读，并保留最后一次查询错误。

启动超时时，引擎 JVM 仍在运行的情况下，冒烟脚本会用同一套 JDK 的 `jcmd Thread.print -l` 采集线程栈。诊断另有 3 秒预算，线程栈或采集失败原因会附在原始超时信息之后。

场景关闭时调用 `AutomationBridge.close()` 停止会话。桥接也会在 JVM 退出时关闭接口。描述符在所在目录原子发布。该目录的 `.cyan-potion-sessions.lock` 在多个桥接进程间协调发布和清理，只删除令牌仍属于本次会话的描述符。 等待发布锁时可以中断启动，桥接会保留已发布的上一份会话描述符。

## 维护要求

新增游戏能力时，同步维护命令 schema、界面入口和自动化测试。新增规则应由界面与自动化调用同一实现；不要增加只有测试路径才能成功的旁路。图形截图必须来自实际窗口；无窗口测试画面应明确标注运行模式。扩展协议时补充握手、错误、通知和真实进程测试。

字体样张的 `font_page` 与原生窗口的 Page Up / Page Down 共用翻页逻辑。发现接口公布整数 `page` 的范围。`engine_status.displayed` 按卡片顺序列出所用字体 ID，`engine_events` 记录成功翻页后的状态。`scripts/font-library-smoke.mjs` 逐页读取状态、事件和真实窗口截图，并检测每款字体在两种字号下的字形像素。[字体样张启动方法](../demo/README.md#font-library-gallery)

模型示例的 `baiqi_pose` 切换白绮 611 的 GLB 形态、动作时间和相机。`delta_pose` 采样 Delta 的闭眼、换装表情和右手动作，加载 Cubism Core 时由发现接口公布。原生窗口的快捷键和两条 MCP 命令复用同一入口。`scripts/model-rendering-smoke.mjs` 在原生窗口检查命令、状态、事件和实际帧缓冲的 PNG。 [模型示例启动方法](../demo/README.md#model-rendering-demo)

chess 的接入、启动和测试方法会记录在其模块 README 中。Codex 的项目配置使用 `.codex/config.toml`，参见 [OpenAI 官方 MCP 配置文档](https://developers.openai.com/codex/mcp)。

《余烬堤》的建造、炼晶、波次与工坊由同一战斗规则处理。发现接口公布地图、建筑、晶石、洪压和逻辑坐标的取值范围。 `engine_status.battle` 提供当前通路 `routes`、波次预告 `nextWave`、晶位、敌人与收支，`ui.buttons` 提供点击区域。手动时钟的 `step` 可让回归在某一战斗时刻停住。 `scripts/ember-weir-smoke.mjs` 分别验证原生窗口和无窗口实例。 [《余烬堤》启动与命令](../ember-weir/README.md)

《余烬堤》的 `engine_status.gamepad` 报告 `UNAVAILABLE`、`LOADING`、`READY` 或 `FAILED`。Windows 的 SDL 手柄在后台进入就绪状态，窗口在 `LOADING` 时就能接收键鼠和 MCP 操作。无窗口实例报告 `UNAVAILABLE`。

《英雄道途末》的 `ui_key` 用 Z 切换冲刺，切换瞬间保留速度。回到普通模式后，超出普通上限的速度随游戏帧衰减。两种模式的 WASD 都提供持续加速度，松开方向键会保留速度。菜单、地图和篝火界面暂停角色移动并保留速度，关闭后恢复移动。`player.running` 报告冲刺模式，`player.velocity` 报告两种模式的速度分量，`player.sprintVelocity` 报告冲刺模式下的同一速度，单位均为世界像素每秒。`player.inCombat` 报告战斗状态。手动时钟下的无参数命令 `ui_focus_lost` 走原生窗口失焦的输入清理规则，供路线回归在取景点停稳。

《英雄道途末》的 `engine_status.worldSpeedLimit` 报告世界速度上限。主角及可见敌人的 `movementSpeed` 为当前帧实际移动速率，`attackPower` 为角色攻击力。`player.hands`、武器详情及可见敌人的 `attackStats` 包含基础攻击力、基础攻击速度、速度追加攻击力及伤害类型。`--field` 回归通过 MCP 操作，在扑击命中当帧验证双方的速度、伤害和攻击动作。

疾驰的技力消耗随有效方向输入结算，放开方向键时可免费滑行。两种移动模式下，按下某轴速度的反方向键会以两倍加速度制动。`player.running` 也对应人物栏上方的疾驰靴图标。`ui_pointer` 在主世界和练武场都能更新待命武器朝向，`player.weaponPointer` 返回同一组屏幕坐标。`canal.interactionPrompt` 返回当前可见的 E 键动作及对象。

`player.actionAge` 是出招后的帧数，`player.hitArea` 仅在命中生效的帧发布随人物移动的世界坐标、朝向和形状。敌人的 `pursuitSpeed` 是其目标追击速率，`movementSpeed` 是碰撞后的实际速率。脱离追击后重新靠近时，可通过 `canal.enemies` 验证血量和仇恨。

`player.impactAcceleration` 和 `canal.enemies[].impactAcceleration` 是外力冲击阈值，单位为世界像素/秒²。通过移动键撞墙，或者用 Q 击退可移动的普通敌人后，受伤单位的 `kineticHit` 报告最近一次冲击的 `damage`、`frame` 和 `source`（`WALL` 或 `FORCE`）。可以对照生命值和 `player.velocity` 核对扣血及切向滑动。

`canal.enemies[].mobileAttack` 表示该招可以边移动边出手。起手和命中时，`attackOrigin` 显示实际危险区的世界坐标和朝向。移动招式的攻击原点随敌人移动，指定地点脉冲的原点在起手时确定。

主角和敌人的 `mass` 与 `bodyRadius` 分别是千克和世界像素。角色发生接触后，`bodyContact` 显示接触对象、模拟帧、接触点和施力法线。角色相撞扣血时，`kineticHit.source` 为 `BODY`。

`canal.enemyDeaths` 返回可见的死亡动画，包括敌人标识、死亡坐标、已经播放的帧数和总时长。相同坐标的战利品在 `canal.targets` 中，可以在动画期间拾取。

坐篝火后使用 `campfire_action SAVE` 打开手动备份，`menu.saves.mode` 为 `BACKUP`，以 `SAVE_SLOT` 选择编号 1 到 5。ESC 菜单的 `SAVES` 页为 `LOAD`，以 `LOAD_SLOT` 选择编号 0 到 5。可执行的槽位带 `action` 和 `bounds`。两处使用 `CONFIRM` 确认。

用 `campfire_action STORAGE` 打开共用仓库。`canal.storage` 按 `BACKPACK` 和 `WAREHOUSE` 返回各栏页数、物品副本、`sortBounds` 和 `dropBounds`。悬停副本时 `detail` 返回形状、特性、可用的装备数据和来历。左键拖到同栏会整理顺序，拖到另一栏会存取。可通过 `ui_scroll` 翻动指针所在栏。`storage_action` 提供 `SELECT`、`PREVIOUS`、`NEXT`、`MOVE_ONE`、`MOVE_STACK` 和 `MOVE_MATERIALS`。使用 `SORT` 时传入 `sort`，可选 `NAME`、`KIND`、`CELLS`、`TRAITS`。使用 `REORDER` 时传入 `item`、`copy` 和可选的目标 `target`，目标形如 `{"item":"CANAL_ORE","copy":0}`。单件跨栏也可指定另一栏的目标。剧情道具留在背包。

沉砂渠用 `ui_key` 的 E 交互。`canal.minimap` 报告右下角 3 倍视野的小地图。按 M 开关大地图，默认居中玩家并覆盖宽高各 6 倍视野，可用 WASD 和鼠标拖动平移，`ui_scroll` 缩放，按 R 恢复默认视图。通过 `campfire_action` 的 `TRAVEL` 打开传送地图，然后点击 `canal.worldMap.destinations` 中已解锁的篝火。调合盘通过 `ui_mouse` 选择配方槽素材、切换坩埚、拖放素材或右键取回，`ui_pointer` 移动和悬停，`ui_scroll` 双向旋转。`alchemy_action` 提供选料、换坩埚和确认制作。`canal.alchemy.gridBounds` 和 `tileSize` 给出调合盘的位置和格距。开放调合台时可读取 `confirmBounds`，产物出现后有 `productBounds`。形状格子的 `plane` 对应界面中显示的位面色板。冒烟脚本核对两种运行模式下的状态、事件、截图和重启读档。 [游戏命令与验证](../the-end-of-the-heroic-way/README.md#mcp-与验证)

《英雄道途末》在 Windows 原生运行中可于手柄初始化期间执行命令。`engine_status.gamepad` 显示就绪状态，完成后 `engine_events` 可读取一次 `gamepad_ready` 事件。

《英雄道途末》的原生手动时钟会话提供无参数的 `resume_realtime`。命令释放按住的自动化输入并恢复实时操作。成功后 `engine_status.manualClock` 为 false，且 `engine_commands` 不再列出 `step` 或 `resume_realtime`。录制的结束命令可独立调用。

跨区捷径用 `ui_key` 的 E 从可操作的一侧解锁，再按 E 查看路线。`canal.worldMap.shortcuts` 以路线 ID 为键，包含方向 `oneWay`、可启程状态 `available` 和图上的 `start`、`end`、`destination` 坐标。点击可用路线或目的地使用 `ui_mouse` 的左键按下及释放。首次乘坐会公布 `canal.ride.framesRemaining`，实时模式自动推进，手动模式可以用 `step`。空格可结束过场，往返不改复活点。

篝火菜单的 `canal.campfire.actions` 按操作名提供当前可见按钮的矩形，可用 `ui_mouse` 点击或通过 `campfire_action` 执行。

`canal.areaTitle` 提供跨入新逻辑小区域时左上角显示的区名，约 1 秒后变为 `null`。计时使用现实时间。

新档开场的彩玉回响可从 `canal.ritualAwakening` 观察。靠近铜铭时通过 `ui_key E` 阅读，`canal.inscription` 返回标题和正文。阅读期间世界暂停，按 E 或 ESC 收起。

物品栏用 `ui_pointer` 指向物品图标。`menu.tooltips` 按顺序发布可见提示框，包括 `kind`、`sourceBounds`、`bounds`、`locked` 和 `lockPercent`。物品框锁定后，`triggers` 提供特质悬停区域，移入后可依同一方式打开和锁定子框。锁定使用真实经过时间，暂停中可用 `engine_status` 等待进度。`ui_focus_lost` 会收起浮层。

调合选料窗中，指向一份可替换的候选会在 `canal.alchemy.materialPicker.comparison` 报告当前副本、品质和格数差，以及增减的特性。使用 `ui_pointer` 指向卡片，点击卡片才会更换选定副本。

地图巡检使用 `node scripts/heroic-way-smoke.mjs --headless --audit`。沉砂渠开路检查通过后，脚本用独立存档及 `menu_action` 读取取景点，通过 `engine_screenshot` 保存各区域、连接道路、接点和捷径站点的画面。加 `--world` 可在取景前运行连续主线通行检查。

野外遭遇使用 `canal.enemies` 读取可见敌人的血量、起手模式、屏幕坐标、`level` 和 `grade`。`canal.difficulty` 是当前逻辑区域的首次抵达难度，范围为 0–99。`player.hands.*.attack` 与 `canal.enemies[].attack` 报告攻击形状 `kind`、最大距离 `reach`，以及适用的 `halfAngle`、`width` 或 `innerRadius`。与 `canal.targets` 中的战利品或首领挑战交互时使用 `ui_key` 的 E。用 `menu_action` 的 `EQUIP`、`UNEQUIP` 操作 `player.equipment` 中的部位，`EQUIP_TITLE`、`UNEQUIP_TITLE` 操作称号。装备栏用 `EQUIPMENT_SLOT` 选择部位，`EQUIPMENT_PAGE PREVIOUS/NEXT` 翻页，`EQUIPMENT_CANDIDATE` 使用 `menu.equipment.candidates` 给出的当前页 `value` 预览对应副本，`EQUIPMENT_CONFIRM` 确认换装，`EQUIPMENT_CANCEL` 取消预览。`menu.equipment.ranges` 提供双手共享比例、原点及战斗范围，`comparison` 报告换装前后的战斗属性和词条加成。运行 `node scripts/heroic-way-smoke.mjs --field` 验证真实窗口的野外战斗和装备，加 `--headless` 验证无窗口逻辑。

野外回归在仪式外厅通路采样同一边缘地块的两种材质，读取该处新巡逻敌人的屏幕坐标，并留存场景和地图截图。

图鉴使用 `menu_action` 打开 `TAB CODEX`。用 `CODEX_SECTION` 切换 `ENEMIES`、`ITEMS`、`ALCHEMY`、`TRAITS`、`CATEGORIES`，`CODEX_PAGE PREVIOUS/NEXT` 翻页，`SELECT_CODEX_ENTRY` 接受当前图鉴的条目标识。坐标来自 `menu.tabs` 以及 `menu.codex.sections`、`entries` 和翻页范围。处于敌人图鉴时，原有 `TAB BESTIARY`、`BESTIARY_PAGE`、`SELECT_ENEMY` 与 `menu.bestiary` 兼容。`menu.bestiary.detail.portraitBounds` 给出所选敌人图像在截图中的区域。`menu.bestiary.detail.traits` 只在揭露后返回对应的 `value`，揭露至少一半后才返回 `origin`。熟悉程度和双方实际伤害倍率以百分比呈现。道具详情用 `materialRoles` 列出全部素材分类，并在炼金解锁后返回 `fixedComponents`。配方详情返回解锁条件，解锁后返回实际 `slots[].accepted` 、唯一成品 `product` 和可独立满足的 `effectConditions`。配方图鉴和调合盘为种类槽返回相同的 `category`，固定道具槽用 `requiredItem`。`menu.codex.links` 提供各个可点链接的 `bounds` 和 `value`，后者可传给 `CODEX_LINK`。在种类图鉴用 `CODEX_MEMBERS_PAGE` 翻动成员页。调合盘的 `categoryBounds` 或 `alchemy_action OPEN_CATEGORY` 加当前槽位 `slot` 打开种类，按 ESC 或 `CLOSE_ALCHEMY_CODEX` 返回调合。素材选择窗的种类下拉来自 `controls.category`，当前筛选值来自 `filters.category`。特质详情返回实际效果、通用标记，以及固有特质的 `sources`。持有梦灯时，已获胜的精英及首领可在 `canal.targets` 中出现带 `memory: true` 的交互，仍用 E 触发。`INVENTORY_PAGE PREVIOUS/NEXT` 翻动物品栏，`menu.itemsOnPage` 带对应的点击坐标，所选道具的来历通过 `menu.detail.origin` 返回。

堵塞泵口的 E 交互打开 `canal.pumpPour`。`options` 每条对应单件药剂，包含 `item`、`copy` 和 `bounds`。点击选定后，再点击 `confirmBounds` 扣除这一件。可用滚轮或 `previousBounds`、`nextBounds` 翻页。预警使用现有的 `windup` 剩余帧数，25 帧亮边，12 帧开始单次闪边，0 帧结算。野外敌人的 `form` 是所用的骨架外形，`strikeAge` 在触发伤害判定时为 0，随后随收招帧递增，非出手阶段为 −1。

泵轮启动后，`canal.drainFall` 在 90 帧内从 0 增到 1，对应现场水尺与近处退水演出。`canal.drained` 表示路线已经开放。实体后闸的 E 交互可从 `canal.targets` 的 `openingSide` 和 `open` 确认，开启后仍在原世界层步行往返。

守闸者半血后，`canal.enemies[].gateFlood` 显示泄洪阶段 `phase`、本轮帧数 `age`、玩家是否位于泄洪带 `inChannel`、是否位于移动洪峰内 `atCrest` 及本轮是否已经结算接触 `contact`。

`canal.enemies[].attackCue` 报告普通起手、格挡提示和短闪阶段，分别为 `WINDUP`、`GUARD`、`ROLL`。启动 JVM 时可加 `-DheroicWay.contactOverlay=true`，截图会显示当前武器前沿的地面投影，用于核对武器姿势和命中形状。

`player.movementFeedback` 在有效帧报告近墙预警、擦墙或刚体冲击反馈的类型、世界坐标和接触方向。扣血仍由 `player.kineticHit` 独立报告。

守台者开战后，`canal.enemies[].stage` 提供屏风坐标及换景状态。守炉炼金术士半血后，`canal.enemies[].vent` 提供当前出口、半径、蓄压帧数以及是否正在喷发。

普通地图的 `canal.worldMap.gates` 给出当前视野内已探索的实体门坐标、开启状态和机关条件。通过 E 读到值班册等观察记录时，对应图鉴条目的字段可直接在 `menu.bestiary.detail.traits` 中读取。

`canal.pumpPour.options[].effect` 显示这份药剂会清理哪条通路。泵正常运转时，仍可用同一交互选择未投过的渗透剂或挂壁剂。

物品详情和仓库条目用 `protected` 报告副本保护状态。物品栏选中副本后可通过 `menu_action TOGGLE_PROTECTION` 切换，也可点击 `protectionBounds`。仓库可使用 `storage_action TOGGLE_PROTECTION`，可指定 `item` 与 `copy`，省略时操作当前选中副本。选料窗的来源下拉坐标在 `controls.source`。

取得炉心扳手后，调合的 `REFINE_ORE` 配方加入 `canal.alchemy.recipes`。物品栏手持装备详情的 `role` 和 `compare` 提供打法标签以及相对左右手现用装备的距离和格挡角变化。

`canal.observation` 发布当前持有的【彩】、祝福数量、累计回流和彩玉的下次祝福费用。具备条件时可以点击篝火里的「交付彩玉」，也可用 `campfire_action BLESS`。

在仪式内室靠近 `FINAL_AUDIENCE` 按 E，随后点击 `canal.finale.options.OBSERVE` 或 `REFUSE` 中的矩形。`phase` 是当前演出，`outcome` 是已写入的决定或结果。战败结局的关闭按钮打开读档列表。战胜后的演出通过拾取观察纪事触发。

篝火传送的 `canal.worldMap.destinations` 报告图上可见的标记。`canal.worldMap.destinationList.rows` 按篝火 ID 提供右侧按钮的矩形，地图缩放和平移后仍能点击这些按钮。`ui_scroll` 在指针位于列表时滚动列表，`ui_key` 的 R 重新框出全部目的地。普通大地图的 R 回到玩家附近。

点击配方槽会打开素材选择子窗口。`canal.alchemy.materialPicker.controls` 提供筛选和翻页坐标，`filters` 报告已启用条件，`entries` 按份列出当前页的形状、特性标识、`source`、`copy` 和点击坐标。`SELECT_MATERIAL` 可传 `source: "WAREHOUSE"` 使用仓库副本，省略时用背包，`copy` 按来源分别编号。下拉选项和点击坐标见 `dropdown.options`，`ui_scroll` 翻动物品或已打开的下拉栏。`traits` 在详情中提供显示名和效果说明。

`alchemy_action CRAFT` 在有可继承特性时打开 `canal.alchemy.traitPicker`，此时用料仍未消耗。候选项的标识、来源、是否可选和点击矩形在 `entries`，`selected` 和 `limit` 给出已选特性和上限，`traits` 是当次可获得的成品特性。鼠标点击或 `TOGGLE_TRAIT` 传入 `trait` 可勾选或取消。 `CONFIRM_TRAITS` 完成调合，`CANCEL_TRAITS` 或 ESC 返回原盘面。`ui_scroll` 可翻页。

物品详情和选料副本带 `quality`，仓库排序可用 `QUALITY`，选料排序可用 `HIGH_QUALITY` 或 `LOW_QUALITY`。就绪成品的品质为 `canal.alchemy.productQuality`，继承窗口也带 `quality`。`menu.detail.restoreAmount` 是所选药剂的实际恢复量，使用时受剩余可恢复资源限制。

Maven 在 `process-classes` 阶段写入各模块的 `target/runtime-classpath.txt`，常规 `test`、`package` 和游戏构建脚本都会执行该阶段。构建还将参与解析的同仓模块清单记录在 `target/runtime-classpath-inputs`。PowerShell 与 Node 启动器沿用启动模块的依赖选择，并在运行 JVM 前检查记录覆盖的共享模块是否改用了外部依赖。已有手工清单可继续使用。更新共享模块依赖后，可以从仓库根目录用 `-pl src/<game-id> -am process-classes` 刷新要启动的游戏及其依赖模块。

Node 启动器把类路径和 Java 启动故障的诊断写入标准错误。缺少构建产物时会列出所需路径。找不到 Java 时可检查 `JAVA_HOME` 或 `PATH`。
