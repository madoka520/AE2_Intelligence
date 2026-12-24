---
item_ids:
- ae2intelligence:smart_cell_housing
- ae2intelligence:smart_storage_cell_1k
- ae2intelligence:smart_storage_cell_4k
- ae2intelligence:smart_storage_cell_16k
- ae2intelligence:smart_storage_cell_64k
- ae2intelligence:smart_storage_cell_256k
- ae2intelligence:smart_storage_cell_1m
- ae2intelligence:misc_storage_cell
- ae2intelligence:smart_storage_cell_16m
- ae2intelligence:smart_storage_cell_64m
- ae2intelligence:smart_storage_cell_256m
navigation:
  parent: ae2intelligence:index.md
  title: ME智能深度存储元件
  icon: ae2intelligence:misc_storage_cell
  position: 50
---

# ME 智能深度存储元件

<Column>
  <Row>
    <ItemImage id="smart_storage_cell_1k" scale="3" />
    <ItemImage id="smart_storage_cell_4k" scale="3" />
    <ItemImage id="smart_storage_cell_16k" scale="3" />
    <ItemImage id="smart_storage_cell_64k" scale="3" />
    <ItemImage id="smart_storage_cell_256k" scale="3" />
  </Row>
  <Row>
    <ItemImage id="smart_storage_cell_1m" scale="3" />
    <ItemImage id="misc_storage_cell" scale="3" />
    <ItemImage id="smart_storage_cell_16m" scale="3" />
    <ItemImage id="smart_storage_cell_64m" scale="3" />
    <ItemImage id="smart_storage_cell_256m" scale="3" />
  </Row>
</Column>

ME 智能深度存储元件是一类面向**零散物品**的[存储元件](ae2:items-blocks-machines/storage_cells.md)。普通存储元件的每个类型槽都可能被少量物品占用，大宗存储空间因此被挤占；智能深度存储元件专门收纳这类物品，使主存储元件保持整洁。

它以 AE2 的 1k 至 256k 存储组件（以及装配 MEGA Cells 后的 1M 至 256M 组件）为容量基准，配合专属的 <ItemLink id="ae2intelligence:smart_cell_housing" /> 制成，共十个容量档位。放入 <ItemLink id="ae2:drive" /> 或 <ItemLink id="ae2:chest" /> 后即成为网络存储。

## 工作方式

元件围绕可配置的**数量上限（Limit）**工作，默认值为 1,000，手持元件右键可调整。以下四项规则均以 Limit 为判定依据：

- **合成链原料不收**：任何已编码样板的输入物品（含模糊替代输入）不会进入本元件；中间产物留在主存储，供自动合成取用。例外：非消耗性模具（压制后留存于机器中的物品，如压印模板）可以进入本元件。
- **新类型吸收**：网络中尚未存储的物品类型，若单批入库后总量仍低于 Limit，则视为零散物品**整批**进入本元件；一批入库会使总量达到 Limit 及以上时视为大宗物品，**整批**流向主存储。网络中已有的物品不会进入本元件。
- **零散与大宗物品的分界**：某物品的网络总量低于 Limit 时由本元件收纳，达到 Limit 后即视为大宗物品，由主存储管理。
- **IO 端口的整理依据**：元件置于 <ItemLink id="ae2:io_port" /> 中时，「从网络提取」方向会把总量低于 Limit 的物品收入元件，「清空到网络」方向会把总量达到 Limit 的物品移回网络。

从终端（含有线与无线终端）存入同样按上述规则判定，元件内每种物品的存量始终低于 Limit；从终端取出不受限制。元件数据以 AE2 原生格式保存在物品自身，取下后内容不会丢失。

## 容量

智能深度存储元件的容量由两个量描述：**字节**（与原生元件相同，决定物品总量）与**类型上限**。与原生元件固定的 63 类型不同，类型上限由 Limit 推导：

> 类型上限 = 字节 × 8 ÷ Limit（下限 1，上限 16,384）

每种物品的存量不超过 Limit，因此元件在任意 Limit 下都可由 类型数 × Limit 恰好填满，容量不会闲置。

| 容量 | 字节 | Limit 1,000 时类型数 | Limit 100 时类型数 |
|---|---:|---:|---:|
| 1k | 1,024 | 8 | 81 |
| 4k | 4,096 | 32 | 327 |
| 16k | 16,384 | 131 | 1,310 |
| 64k | 65,536 | 524 | 5,242 |
| 256k | 262,144 | 2,097 | 16,384 |
| 1M 及以上 | 1,048,576+ | 8,388+ | 16,384 |

Limit 的调整规则如下：

- 上限不超过元件的字节数。因此类型上限始终不低于 8，元件不会退化为单一类型的仓库；默认值 1,000 在 1k 元件（1,024 字节）上同样有效。
- 上限不超过 字节 × 8 ÷ 已存类型数。调整不会使类型上限低于已有存量，已存物品永不受影响。
- 降低 Limit 与设为 0 不受限制。Limit 为 0 时元件只出不进，配合 IO 端口的「清空到网络」方向即可清空元件；误设后可直接改回原值，无需先清空元件。

## 合成

智能元件外壳由原版元件外壳配方中的底排金属替换为 <ItemLink id="minecraft:amethyst_shard" /> 制成；元件本身按「外壳 + 存储组件」合成，与化学品存储元件等 AE2 附属元件的惯例一致。

<Row>
  <RecipeFor id="ae2intelligence:smart_cell_housing" />
  <RecipeFor id="ae2intelligence:smart_storage_cell_16k" />
</Row>

1M 及以上的档位需要 MEGA Cells 的对应存储组件：

<Row>
  <RecipeFor id="ae2intelligence:smart_storage_cell_1m" fallbackText="" />
  <RecipeFor id="ae2intelligence:misc_storage_cell" fallbackText="" />
</Row>

## 升级

与原生元件相同：低档元件与高一档存储组件合成即升级为高档元件，低档组件原样退还，净花费恰为两档差额；元件中已存的物品与 Limit 设置完整保留。

<Row>
  <Recipe id="ae2intelligence:smart_storage_cell_64k" />
  <Recipe id="ae2intelligence:smart_storage_cell_256k" />
</Row>

升级链覆盖全部十个档位：1k 至 256k 使用 AE2 组件，256k 以上需要 MEGA Cells。未安装 MEGA Cells 时最高可用档位为 256k，与原生 AE2 止于 256k、更大容量由 MEGA Cells 提供的层级划分一致。

## 部署

新类型由优先级最高的驱动器获得：优先级相同时，网络按挂载顺序分配，先挂载的驱动器会直接收纳新类型，本元件可能始终无法获得新类型。应将存放本元件的 <ItemLink id="ae2:drive" /> 的优先级设置为高于主存储驱动器（驱动器界面中的 + / − 按钮），并避免与主存储元件共用驱动器——优先级作用于整台驱动器。
