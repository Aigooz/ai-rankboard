"""Curated mobile hardware facts with explicit, attributable provenance.

The catalog is deliberately conservative: a value is only present when the
linked page states it. Missing data stays missing, and retail listings never
establish specifications. The initial release covers eight phones and three
chips whose pages were checked on 2026-11-28.
"""

from __future__ import annotations

from datetime import datetime, timezone
from typing import Any
from urllib.parse import urlsplit

HARDWARE_VERSION = 2
OBSERVED_AT = "2026-11-28"


HARDWARE_SOURCES = [
    {
        "id": "apple",
        "name": "Apple 官方技术规格",
        "tier": "S0",
        "kind": "manufacturer",
        "url": "https://support.apple.com/zh-cn/125090",
        "collection_mode": "curated",
    },
    {
        "id": "huawei",
        "name": "华为官方规格",
        "tier": "S0",
        "kind": "manufacturer",
        "url": "https://consumer.huawei.com/cn/phones/mate70/specs/",
        "collection_mode": "curated",
    },
    {
        "id": "oppo",
        "name": "OPPO 官方规格",
        "tier": "S0",
        "kind": "manufacturer",
        "url": "https://www.oppo.com/cn/smartphones/series-find-x/find-x9-pro/specs/",
        "collection_mode": "curated",
    },
    {
        "id": "vivo",
        "name": "vivo 官方规格",
        "tier": "S0",
        "kind": "manufacturer",
        "url": "https://www.vivo.com.cn/vivo/param/x300pro",
        "collection_mode": "curated",
    },
    {
        "id": "honor",
        "name": "荣耀官方规格",
        "tier": "S0",
        "kind": "manufacturer",
        "url": "https://www.honor.com/cn/phones/honor-magic8-pro/spec/",
        "collection_mode": "curated",
    },
    {
        "id": "samsung",
        "name": "Samsung 官方产品页",
        "tier": "S0",
        "kind": "manufacturer",
        "url": "https://www.samsung.com.cn/smartphones/galaxy-s26-ultra/specs/",
        "collection_mode": "curated",
    },
    {
        "id": "qualcomm",
        "name": "Qualcomm 官方产品页",
        "tier": "S0",
        "kind": "chipset_manufacturer",
        "url": "https://www.qualcomm.com/smartphones/products/8-series/snapdragon-8-elite-gen-5",
        "collection_mode": "curated",
    },
    {
        "id": "mediatek",
        "name": "MediaTek 官方产品页",
        "tier": "S0",
        "kind": "chipset_manufacturer",
        "url": "https://www.mediatek.com/dimensity-9500",
        "collection_mode": "curated",
    },
    {
        "id": "xiaomi",
        "name": "Xiaomi 官方规格",
        "tier": "S0",
        "kind": "manufacturer",
        "url": "https://www.mi.com/global/product/xiaomi-17/specs/",
        "collection_mode": "curated",
    },
    {
        "id": "antutu",
        "name": "安兔兔排行榜",
        "tier": "S2",
        "kind": "independent_benchmark",
        "url": "https://www.antutu.com/ranking/",
        "collection_mode": "link_only",
        "note": "第三方性能榜入口；榜单会改版且页面含动态数据，本站不镜像名次或分数。",
    },
    {
        "id": "dxomark",
        "name": "DXOMARK",
        "tier": "S2",
        "kind": "independent_review",
        "url": "https://www.dxomark.com/smartphones/",
        "collection_mode": "link_only",
        "note": "第三方影像、屏幕等评测入口；协议版本不同不可直接混比，本站不镜像分数。",
    },
    {
        "id": "socpk",
        "name": "SOCPK 芯片资料",
        "tier": "S2",
        "kind": "independent_database",
        "url": "https://www.socpk.com/",
        "collection_mode": "link_only",
        "note": "仅作第三方交叉核验入口；公开可访问不等于允许批量转载。",
    },
    {
        "id": "geekerwan",
        "name": "极客湾",
        "tier": "S2",
        "kind": "independent_review",
        "url": "https://www.geekerwan.com/",
        "collection_mode": "link_only",
        "note": "保留第三方评测入口；当前站点无法稳定解析，不镜像榜单或伪造名次。",
    },
    {
        "id": "jd",
        "name": "京东",
        "tier": "S3",
        "kind": "retail",
        "url": "https://www.jd.com/",
        "collection_mode": "link_only",
        "note": "仅作购买入口；不绕过登录、验证码或反爬读取价格，不以商品页推断规格。",
    },
    {
        "id": "taobao",
        "name": "淘宝",
        "tier": "S3",
        "kind": "retail",
        "url": "https://www.taobao.com/",
        "collection_mode": "link_only",
        "note": "仅作购买入口；不绕过登录、验证码或反爬读取价格，不以商品页推断规格。",
    },
]


def _claim(
    product_slug: str,
    field_key: str,
    label: str,
    value: Any,
    unit: str | None,
    source_id: str,
    source_url: str,
    *,
    category: str,
) -> dict:
    return {
        "product_slug": product_slug,
        "field_key": field_key,
        "label": label,
        "value": value,
        "numeric_value": value if isinstance(value, (int, float)) else None,
        "unit": unit,
        "category": category,
        "source_id": source_id,
        "source_url": source_url,
        "source_tier": "S0",
        "verification": "official_page",
        "observed_at": OBSERVED_AT,
    }


PRODUCTS = [
    {
        "slug": "iphone-17-pro",
        "kind": "phone",
        "brand": "Apple",
        "display_name": "iPhone 17 Pro",
        "model_code": "iPhone 17 Pro",
        "release_year": 2025,
        "release_date": None,
        "soc_slug": "apple-a19-pro",
        "source_id": "apple",
        "source_url": "https://support.apple.com/zh-cn/125090",
    },
    {
        "slug": "huawei-mate70",
        "kind": "phone",
        "brand": "华为",
        "display_name": "HUAWEI Mate 70",
        "model_code": "Mate 70",
        "release_year": None,
        "release_date": None,
        "soc_slug": None,
        "source_id": "huawei",
        "source_url": "https://consumer.huawei.com/cn/phones/mate70/specs/",
    },
    {
        "slug": "oppo-find-x9-pro",
        "kind": "phone",
        "brand": "OPPO",
        "display_name": "OPPO Find X9 Pro",
        "model_code": "PLG110",
        "release_year": None,
        "release_date": None,
        "soc_slug": "mediatek-dimensity-9500",
        "source_id": "oppo",
        "source_url": "https://www.oppo.com/cn/smartphones/series-find-x/find-x9-pro/specs/",
    },
    {
        "slug": "vivo-x300-pro",
        "kind": "phone",
        "brand": "vivo",
        "display_name": "vivo X300 Pro",
        "model_code": "V2502A",
        "release_year": 2025,
        "release_date": "2025-10",
        "soc_slug": "mediatek-dimensity-9500",
        "source_id": "vivo",
        "source_url": "https://www.vivo.com.cn/vivo/param/x300pro",
    },
    {
        "slug": "honor-magic8-pro",
        "kind": "phone",
        "brand": "荣耀",
        "display_name": "荣耀 Magic8 Pro",
        "model_code": None,
        "release_year": None,
        "release_date": None,
        "soc_slug": "qualcomm-snapdragon-8-elite-gen-5",
        "source_id": "honor",
        "source_url": "https://www.honor.com/cn/phones/honor-magic8-pro/spec/",
    },
    {
        "slug": "samsung-galaxy-s26-ultra",
        "kind": "phone",
        "brand": "Samsung",
        "display_name": "Samsung Galaxy S26 Ultra",
        "model_code": None,
        "release_year": None,
        "release_date": None,
        "soc_slug": "qualcomm-snapdragon-8-elite-gen-5",
        "source_id": "samsung",
        "source_url": "https://www.samsung.com.cn/smartphones/galaxy-s26-ultra/specs/",
    },
    {
        "slug": "xiaomi-17",
        "kind": "phone",
        "brand": "小米",
        "display_name": "Xiaomi 17",
        "model_code": None,
        "release_year": None,
        "release_date": None,
        "soc_slug": "qualcomm-snapdragon-8-elite-gen-5",
        "source_id": "xiaomi",
        "source_url": "https://www.mi.com/global/product/xiaomi-17/specs/",
    },
    {
        "slug": "xiaomi-17-ultra",
        "kind": "phone",
        "brand": "小米",
        "display_name": "Xiaomi 17 Ultra",
        "model_code": None,
        "release_year": None,
        "release_date": None,
        "soc_slug": "qualcomm-snapdragon-8-elite-gen-5",
        "source_id": "xiaomi",
        "source_url": "https://www.mi.com/global/product/xiaomi-17-ultra/specs/",
    },
    {
        "slug": "apple-a19-pro",
        "kind": "chip",
        "brand": "Apple",
        "display_name": "Apple A19 Pro",
        "model_code": "A19 Pro",
        "release_year": 2025,
        "release_date": None,
        "source_id": "apple",
        "source_url": "https://support.apple.com/zh-cn/125090",
    },
    {
        "slug": "qualcomm-snapdragon-8-elite-gen-5",
        "kind": "chip",
        "brand": "Qualcomm",
        "display_name": "第五代骁龙 8 至尊版",
        "model_code": "Snapdragon 8 Elite Gen 5",
        "release_year": None,
        "release_date": None,
        "source_id": "qualcomm",
        "source_url": "https://www.qualcomm.com/smartphones/products/8-series/snapdragon-8-elite-gen-5",
    },
    {
        "slug": "mediatek-dimensity-9500",
        "kind": "chip",
        "brand": "MediaTek",
        "display_name": "MediaTek 天玑 9500",
        "model_code": "Dimensity 9500",
        "release_year": None,
        "release_date": None,
        "source_id": "mediatek",
        "source_url": "https://www.mediatek.com/dimensity-9500",
    },
]


_APPLE_URL = "https://support.apple.com/zh-cn/125090"
_HUAWEI_URL = "https://consumer.huawei.com/cn/phones/mate70/specs/"
_OPPO_URL = "https://www.oppo.com/cn/smartphones/series-find-x/find-x9-pro/specs/"
_OPPO_PAGE = "https://www.oppo.com/cn/smartphones/series-find-x/find-x9-pro/"
_VIVO_URL = "https://www.vivo.com.cn/vivo/param/x300pro"
_HONOR_URL = "https://www.honor.com/cn/phones/honor-magic8-pro/spec/"
_SAMSUNG_URL = "https://www.samsung.com.cn/smartphones/galaxy-s26-ultra/specs/"
_SAMSUNG_PAGE = "https://www.samsung.com.cn/smartphones/galaxy-s26-ultra/"
_XIAOMI_17_URL = "https://www.mi.com/global/product/xiaomi-17/specs/"
_XIAOMI_17_ULTRA_URL = "https://www.mi.com/global/product/xiaomi-17-ultra/specs/"
_QUALCOMM_URL = "https://www.qualcomm.com/smartphones/products/8-series/snapdragon-8-elite-gen-5"
_MEDIATEK_URL = "https://www.mediatek.com/dimensity-9500"


SPEC_CLAIMS = [
    # iPhone 17 Pro
    _claim("iphone-17-pro", "display_size", "显示屏尺寸", 6.3, "英寸", "apple", _APPLE_URL, category="display"),
    _claim("iphone-17-pro", "display_type", "显示屏类型", "超视网膜 XDR OLED", None, "apple", _APPLE_URL, category="display"),
    _claim("iphone-17-pro", "resolution", "分辨率", "2622 × 1206", "像素", "apple", _APPLE_URL, category="display"),
    _claim("iphone-17-pro", "refresh_rate", "最高刷新率", 120, "Hz", "apple", _APPLE_URL, category="display"),
    _claim("iphone-17-pro", "peak_brightness", "峰值亮度（户外）", 3000, "nit", "apple", _APPLE_URL, category="display"),
    _claim("iphone-17-pro", "weight", "重量", 204, "克", "apple", _APPLE_URL, category="body"),
    _claim("iphone-17-pro", "dimensions", "尺寸（高 × 宽 × 厚）", "150.0 × 71.9 × 8.75", "毫米", "apple", _APPLE_URL, category="body"),
    _claim("iphone-17-pro", "water_resistance", "防尘抗水", "IP68", None, "apple", _APPLE_URL, category="body"),
    _claim("iphone-17-pro", "soc", "芯片", "A19 Pro", None, "apple", _APPLE_URL, category="performance"),
    _claim("iphone-17-pro", "cpu_cores", "CPU 核心", 6, "核", "apple", _APPLE_URL, category="performance"),
    _claim("iphone-17-pro", "gpu_cores", "GPU 核心", 6, "核", "apple", _APPLE_URL, category="performance"),
    _claim("iphone-17-pro", "neural_cores", "神经网络引擎核心", 16, "核", "apple", _APPLE_URL, category="performance"),
    _claim("iphone-17-pro", "charging_power", "官方快充测试适配器条件（非固定功率）", 40, "瓦", "apple", _APPLE_URL, category="battery"),
    _claim("iphone-17-pro", "wireless_charging", "MagSafe 无线充电", 15, "瓦", "apple", _APPLE_URL, category="battery"),
    _claim("iphone-17-pro", "battery_life", "视频播放最长续航", 31, "小时", "apple", _APPLE_URL, category="battery"),
    _claim("iphone-17-pro", "storage", "存储容量", "256GB / 512GB / 1TB", None, "apple", _APPLE_URL, category="memory"),
    _claim("iphone-17-pro", "screen_material", "屏幕盖板", "超瓷晶面板 2（正面）、超瓷晶面板（背面）", None, "apple", _APPLE_URL, category="display"),
    _claim("iphone-17-pro", "rear_camera", "后置摄像头", "4800 万像素融合式主摄 + 4800 万像素超广角 + 4800 万像素长焦", None, "apple", _APPLE_URL, category="camera"),
    _claim("iphone-17-pro", "front_camera", "前置摄像头", "1800 万像素", None, "apple", _APPLE_URL, category="camera"),
    _claim("iphone-17-pro", "sim", "SIM 卡", "双卡（nano-SIM）", None, "apple", _APPLE_URL, category="connectivity"),
    _claim("iphone-17-pro", "wifi", "Wi-Fi", "802.11be（Wi-Fi 7），2×2 MIMO", None, "apple", _APPLE_URL, category="connectivity"),
    _claim("iphone-17-pro", "bluetooth", "蓝牙", "Bluetooth 6", None, "apple", _APPLE_URL, category="connectivity"),
    _claim("iphone-17-pro", "nfc", "NFC", "支持读卡器模式", None, "apple", _APPLE_URL, category="connectivity"),
    _claim("iphone-17-pro", "usb", "USB", "USB-C，USB 3（最高 10Gb/s），支持 DisplayPort", None, "apple", _APPLE_URL, category="connectivity"),
    _claim("iphone-17-pro", "uwb", "超宽带", "Apple 第二代超宽带技术芯片", None, "apple", _APPLE_URL, category="connectivity"),

    # HUAWEI Mate 70
    _claim("huawei-mate70", "display_size", "屏幕尺寸", 6.7, "英寸", "huawei", _HUAWEI_URL, category="display"),
    _claim("huawei-mate70", "display_type", "屏幕类型", "OLED，1-120Hz LTPO", None, "huawei", _HUAWEI_URL, category="display"),
    _claim("huawei-mate70", "resolution", "分辨率", "2688 × 1216", "像素", "huawei", _HUAWEI_URL, category="display"),
    _claim("huawei-mate70", "refresh_rate", "最高刷新率", 120, "Hz", "huawei", _HUAWEI_URL, category="display"),
    _claim("huawei-mate70", "touch_sampling", "触控采样率", 300, "Hz", "huawei", _HUAWEI_URL, category="display"),
    _claim("huawei-mate70", "pwm_dimming", "高频 PWM 调光", 1440, "Hz", "huawei", _HUAWEI_URL, category="display"),
    _claim("huawei-mate70", "weight", "重量", 203, "克", "huawei", _HUAWEI_URL, category="body"),
    _claim("huawei-mate70", "dimensions", "尺寸", "160.9 × 75.9 × 7.8", "毫米", "huawei", _HUAWEI_URL, category="body"),
    _claim("huawei-mate70", "water_resistance", "防尘抗水", "IP68 / IP69", None, "huawei", _HUAWEI_URL, category="body"),
    _claim("huawei-mate70", "battery", "电池容量", 5300, "mAh", "huawei", _HUAWEI_URL, category="battery"),
    _claim("huawei-mate70", "charging_power", "有线快充（需 66W 及以上套装）", 66, "瓦", "huawei", _HUAWEI_URL, category="battery"),
    _claim("huawei-mate70", "wireless_charging", "无线快充（需兼容充电器）", 50, "瓦", "huawei", _HUAWEI_URL, category="battery"),
    _claim("huawei-mate70", "battery_rated", "电池额定容量", 5200, "mAh", "huawei", _HUAWEI_URL, category="battery"),
    _claim("huawei-mate70", "wireless_reverse", "无线反向充电", "支持", None, "huawei", _HUAWEI_URL, category="battery"),
    _claim("huawei-mate70", "ram", "运行内存", "12GB", None, "huawei", _HUAWEI_URL, category="memory"),
    _claim("huawei-mate70", "storage", "存储容量", "256GB / 512GB / 1TB", None, "huawei", _HUAWEI_URL, category="memory"),
    _claim("huawei-mate70", "storage_card", "存储卡扩展", "不支持", None, "huawei", _HUAWEI_URL, category="memory"),
    _claim("huawei-mate70", "rear_camera", "后置摄像头", "5000 万像素超光变 + 4000 万像素超广角 + 1200 万像素潜望长焦 + 150 万多光谱通道红枫原色摄像头", None, "huawei", _HUAWEI_URL, category="camera"),
    _claim("huawei-mate70", "front_camera", "前置摄像头", "1300 万像素超广角（f/2.4）", None, "huawei", _HUAWEI_URL, category="camera"),
    _claim("huawei-mate70", "screen_material", "屏幕盖板", "第二代昆仑玻璃", None, "huawei", _HUAWEI_URL, category="display"),
    _claim("huawei-mate70", "os", "操作系统", "HarmonyOS 4.3（可升级至 5.0）", None, "huawei", _HUAWEI_URL, category="software"),
    _claim("huawei-mate70", "wifi", "Wi-Fi", "Wi-Fi 6（802.11ax），2×2 MIMO，HE160", None, "huawei", _HUAWEI_URL, category="connectivity"),
    _claim("huawei-mate70", "bluetooth", "蓝牙", "Bluetooth 5.2", None, "huawei", _HUAWEI_URL, category="connectivity"),
    _claim("huawei-mate70", "usb", "USB", "USB 3.1 Gen 1（标配数据线支持 USB 2.0）", None, "huawei", _HUAWEI_URL, category="connectivity"),
    _claim("huawei-mate70", "nfc", "NFC", "支持", None, "huawei", _HUAWEI_URL, category="connectivity"),
    _claim("huawei-mate70", "starflash", "星闪", "支持，星闪 E1.0", None, "huawei", _HUAWEI_URL, category="connectivity"),
    _claim("huawei-mate70", "satellite", "卫星消息", "北斗卫星消息", None, "huawei", _HUAWEI_URL, category="connectivity"),

    # OPPO Find X9 Pro
    _claim("oppo-find-x9-pro", "display_size", "屏幕尺寸", 6.78, "英寸", "oppo", _OPPO_URL, category="display"),
    _claim("oppo-find-x9-pro", "display_type", "屏幕类型", "AMOLED 柔性屏", None, "oppo", _OPPO_URL, category="display"),
    _claim("oppo-find-x9-pro", "resolution", "分辨率", "2772 × 1272", "像素", "oppo", _OPPO_URL, category="display"),
    _claim("oppo-find-x9-pro", "refresh_rate", "最高刷新率", 120, "Hz", "oppo", _OPPO_URL, category="display"),
    _claim("oppo-find-x9-pro", "touch_sampling", "触控采样率", 240, "Hz", "oppo", _OPPO_URL, category="display"),
    _claim("oppo-find-x9-pro", "peak_brightness", "激发最高亮度", 1800, "nit", "oppo", _OPPO_URL, category="display"),
    _claim("oppo-find-x9-pro", "weight", "重量", 224, "克", "oppo", _OPPO_URL, category="body"),
    _claim("oppo-find-x9-pro", "dimensions", "尺寸", "161.26 × 76.46 × 8.25", "毫米", "oppo", _OPPO_URL, category="body"),
    _claim("oppo-find-x9-pro", "water_resistance", "防尘抗水", "IP66 / IP68 / IP69", None, "oppo", _OPPO_PAGE, category="body"),
    _claim("oppo-find-x9-pro", "soc", "移动平台", "MediaTek 天玑 9500", None, "oppo", _OPPO_URL, category="performance"),
    _claim("oppo-find-x9-pro", "cpu_cores", "CPU 核心", 8, "核", "oppo", _OPPO_URL, category="performance"),
    _claim("oppo-find-x9-pro", "cpu_clock", "最高主频", 4.21, "GHz", "oppo", _OPPO_URL, category="performance"),
    _claim("oppo-find-x9-pro", "battery", "电池容量", 7500, "mAh", "oppo", _OPPO_URL, category="battery"),
    _claim("oppo-find-x9-pro", "charging_power", "有线快充", 80, "瓦", "oppo", _OPPO_URL, category="battery"),
    _claim("oppo-find-x9-pro", "wireless_charging", "无线快充", 50, "瓦", "oppo", _OPPO_URL, category="battery"),
    _claim("oppo-find-x9-pro", "ram", "运行内存", "12GB / 16GB", None, "oppo", _OPPO_URL, category="memory"),
    _claim("oppo-find-x9-pro", "ram_type", "运行内存类型", "LPDDR5X", None, "oppo", _OPPO_URL, category="memory"),
    _claim("oppo-find-x9-pro", "storage", "存储容量", "256GB / 512GB / 1TB", None, "oppo", _OPPO_URL, category="memory"),
    _claim("oppo-find-x9-pro", "storage_type", "存储类型", "UFS 4.1", None, "oppo", _OPPO_URL, category="memory"),
    _claim("oppo-find-x9-pro", "storage_card", "存储卡扩展", "不支持", None, "oppo", _OPPO_URL, category="memory"),
    _claim("oppo-find-x9-pro", "rear_camera", "后置摄像头", "5000 万像素广角 + 2 亿像素长焦 + 5000 万像素超广角", None, "oppo", _OPPO_URL, category="camera"),
    _claim("oppo-find-x9-pro", "front_camera", "前置摄像头", "5000 万像素（f/2.0，21mm，支持 AF）", None, "oppo", _OPPO_URL, category="camera"),
    _claim("oppo-find-x9-pro", "charging_protocols", "快充协议", "80W 超级闪充 / 80W UFCS / 55W PPS / 11.7W PD", None, "oppo", _OPPO_URL, category="battery"),
    _claim("oppo-find-x9-pro", "os", "操作系统", "ColorOS 16.0", None, "oppo", _OPPO_URL, category="software"),
    _claim("oppo-find-x9-pro", "wifi", "Wi-Fi", "Wi-Fi 7", None, "oppo", _OPPO_URL, category="connectivity"),
    _claim("oppo-find-x9-pro", "bluetooth", "蓝牙", "Bluetooth 6.0", None, "oppo", _OPPO_URL, category="connectivity"),
    _claim("oppo-find-x9-pro", "usb", "USB", "USB 3.2 Gen 1", None, "oppo", _OPPO_URL, category="connectivity"),
    _claim("oppo-find-x9-pro", "sim", "SIM 卡", "双 nano-SIM / nano-USIM，双卡双待双通", None, "oppo", _OPPO_URL, category="connectivity"),
    _claim("oppo-find-x9-pro", "nfc", "NFC", "支持", None, "oppo", _OPPO_URL, category="connectivity"),

    # vivo X300 Pro
    _claim("vivo-x300-pro", "display_size", "屏幕尺寸", 6.78, "英寸", "vivo", _VIVO_URL, category="display"),
    _claim("vivo-x300-pro", "display_type", "屏幕类型", "AMOLED，电容式多点触控", None, "vivo", _VIVO_URL, category="display"),
    _claim("vivo-x300-pro", "resolution", "分辨率", "2800 × 1260", "像素", "vivo", _VIVO_URL, category="display"),
    _claim("vivo-x300-pro", "refresh_rate", "最高刷新率", 120, "Hz", "vivo", _VIVO_URL, category="display"),
    _claim("vivo-x300-pro", "weight", "重量", 226, "克", "vivo", _VIVO_URL, category="body"),
    _claim("vivo-x300-pro", "dimensions", "尺寸", "161.98 × 75.48 × 7.99", "毫米", "vivo", _VIVO_URL, category="body"),
    _claim("vivo-x300-pro", "soc", "处理器", "天玑 9500", None, "vivo", _VIVO_URL, category="performance"),
    _claim("vivo-x300-pro", "cpu_cores", "CPU 核心", 8, "核", "vivo", _VIVO_URL, category="performance"),
    _claim("vivo-x300-pro", "cpu_clock", "最高主频", 4.21, "GHz", "vivo", _VIVO_URL, category="performance"),
    _claim("vivo-x300-pro", "process", "制程", "3nm", None, "vivo", _VIVO_URL, category="performance"),
    _claim("vivo-x300-pro", "battery", "电池容量", 6510, "mAh", "vivo", _VIVO_URL, category="battery"),
    _claim("vivo-x300-pro", "charging_power", "有线闪充", 90, "瓦", "vivo", _VIVO_URL, category="battery"),
    _claim("vivo-x300-pro", "wireless_charging", "无线闪充", 40, "瓦", "vivo", _VIVO_URL, category="battery"),
    _claim("vivo-x300-pro", "ram", "运行内存", "12GB / 16GB", None, "vivo", _VIVO_URL, category="memory"),
    _claim("vivo-x300-pro", "storage", "存储容量", "256GB / 512GB / 1TB", None, "vivo", _VIVO_URL, category="memory"),
    _claim("vivo-x300-pro", "ram_type", "运行内存类型", "LPDDR5X Ultra；16GB+1TB 摄影师套装为 LPDDR5X Ultra Pro", None, "vivo", _VIVO_URL, category="memory"),
    _claim("vivo-x300-pro", "storage_type", "存储类型", "UFS 4.1", None, "vivo", _VIVO_URL, category="memory"),
    _claim("vivo-x300-pro", "rear_camera", "后置摄像头", "5000 万像素主摄 + 2 亿像素长焦 + 5000 万像素超广角", None, "vivo", _VIVO_URL, category="camera"),
    _claim("vivo-x300-pro", "front_camera", "前置摄像头", "5000 万像素（f/2.0）", None, "vivo", _VIVO_URL, category="camera"),
    _claim("vivo-x300-pro", "charging_protocols", "充电规格", "90W 有线闪充 + 40W 无线闪充", None, "vivo", _VIVO_URL, category="battery"),
    _claim("vivo-x300-pro", "os", "操作系统", "OriginOS 6（基于 Android 16）", None, "vivo", _VIVO_URL, category="software"),
    _claim("vivo-x300-pro", "wifi", "Wi-Fi", "Wi-Fi 6 / Wi-Fi 7，2×2 MIMO，MU-MIMO", None, "vivo", _VIVO_URL, category="connectivity"),
    _claim("vivo-x300-pro", "bluetooth", "蓝牙", "Bluetooth 6.0", None, "vivo", _VIVO_URL, category="connectivity"),
    _claim("vivo-x300-pro", "usb", "USB", "USB 3.2 Gen 1", None, "vivo", _VIVO_URL, category="connectivity"),
    _claim("vivo-x300-pro", "sim", "SIM 卡", "双 nano-SIM，双卡双待", None, "vivo", _VIVO_URL, category="connectivity"),
    _claim("vivo-x300-pro", "nfc", "NFC", "支持", None, "vivo", _VIVO_URL, category="connectivity"),

    # HONOR Magic8 Pro: values below are copied from the official specification
    # page. Regional or accessory-dependent limits stay in the label.
    _claim("honor-magic8-pro", "display_size", "屏幕尺寸", 6.71, "英寸", "honor", _HONOR_URL, category="display"),
    _claim("honor-magic8-pro", "soc", "处理器", "第五代骁龙 8 至尊版", None, "honor", _HONOR_URL, category="performance"),
    _claim("honor-magic8-pro", "display_type", "屏幕类型", "OLED，120Hz LTPO 自适应刷新率", None, "honor", _HONOR_URL, category="display"),
    _claim("honor-magic8-pro", "resolution", "分辨率", "1256 × 2808", "像素", "honor", _HONOR_URL, category="display"),
    _claim("honor-magic8-pro", "refresh_rate", "最高刷新率", 120, "Hz", "honor", _HONOR_URL, category="display"),
    _claim("honor-magic8-pro", "peak_brightness", "全局峰值亮度", 1800, "nit", "honor", _HONOR_URL, category="display"),
    _claim("honor-magic8-pro", "pwm_dimming", "高频 PWM 调光", 4320, "Hz", "honor", _HONOR_URL, category="display"),
    _claim("honor-magic8-pro", "screen_material", "屏幕盖板", "巨犀玻璃", None, "honor", _HONOR_URL, category="display"),
    _claim("honor-magic8-pro", "dimensions", "尺寸（长 × 宽 × 厚）", "161.15 × 75 × 8.32", "毫米", "honor", _HONOR_URL, category="body"),
    _claim("honor-magic8-pro", "weight", "重量", 219, "克", "honor", _HONOR_URL, category="body"),
    _claim("honor-magic8-pro", "water_resistance", "防尘抗水", "IP68 / IP69 / IP69K", None, "honor", _HONOR_URL, category="body"),
    _claim("honor-magic8-pro", "cpu_cores", "CPU 核心", 8, "核", "honor", _HONOR_URL, category="performance"),
    _claim("honor-magic8-pro", "cpu_clock", "最高主频", 4.6, "GHz", "honor", _HONOR_URL, category="performance"),
    _claim("honor-magic8-pro", "gpu", "GPU", "Adreno 840", None, "honor", _HONOR_URL, category="performance"),
    _claim("honor-magic8-pro", "battery", "电池容量", 7200, "mAh", "honor", _HONOR_URL, category="battery"),
    _claim("honor-magic8-pro", "charging_power", "有线快充", 120, "瓦", "honor", _HONOR_URL, category="battery"),
    _claim("honor-magic8-pro", "wireless_charging", "无线快充", 80, "瓦", "honor", _HONOR_URL, category="battery"),
    _claim("honor-magic8-pro", "wireless_reverse", "无线反向充电", "支持", None, "honor", _HONOR_URL, category="battery"),
    _claim("honor-magic8-pro", "wifi", "Wi-Fi", "Wi-Fi 7 / Wi-Fi 6（802.11be / 802.11ax）", None, "honor", _HONOR_URL, category="connectivity"),
    _claim("honor-magic8-pro", "bluetooth", "蓝牙", "Bluetooth 6.0", None, "honor", _HONOR_URL, category="connectivity"),
    _claim("honor-magic8-pro", "usb", "USB", "USB Type-C，USB 3.2 Gen 1，支持 DP 1.2", None, "honor", _HONOR_URL, category="connectivity"),
    _claim("honor-magic8-pro", "sim", "SIM 卡", "支持双卡", None, "honor", _HONOR_URL, category="connectivity"),
    _claim("honor-magic8-pro", "nfc", "NFC", "支持", None, "honor", _HONOR_URL, category="connectivity"),
    _claim("honor-magic8-pro", "rear_camera", "后置摄像头", "5000 万像素超夜神主摄 + 5000 万像素超广角 + 2 亿像素超夜神长焦", None, "honor", _HONOR_URL, category="camera"),
    _claim("honor-magic8-pro", "front_camera", "前置摄像头", "5000 万像素广角（f/2.0）+ 3D 深感摄像头", None, "honor", _HONOR_URL, category="camera"),
    _claim("honor-magic8-pro", "os", "操作系统", "MagicOS 10（基于 Android 16）", None, "honor", _HONOR_URL, category="software"),

    # Samsung Galaxy S26 Ultra
    _claim("samsung-galaxy-s26-ultra", "display_size", "屏幕尺寸", 6.9, "英寸", "samsung", _SAMSUNG_URL, category="display"),
    _claim("samsung-galaxy-s26-ultra", "display_type", "屏幕类型", "第二代动态 AMOLED", None, "samsung", _SAMSUNG_URL, category="display"),
    _claim("samsung-galaxy-s26-ultra", "resolution", "分辨率", "3120 × 1440", "像素", "samsung", _SAMSUNG_URL, category="display"),
    _claim("samsung-galaxy-s26-ultra", "refresh_rate", "最高刷新率", 120, "Hz", "samsung", _SAMSUNG_URL, category="display"),
    _claim("samsung-galaxy-s26-ultra", "weight", "重量", 214, "克", "samsung", _SAMSUNG_URL, category="body"),
    _claim("samsung-galaxy-s26-ultra", "thickness", "厚度", 7.9, "毫米", "samsung", _SAMSUNG_URL, category="body"),
    _claim("samsung-galaxy-s26-ultra", "water_resistance", "防尘抗水", "IP68", None, "samsung", _SAMSUNG_PAGE, category="body"),
    _claim("samsung-galaxy-s26-ultra", "soc", "处理器", "第五代骁龙 8 至尊版（for Galaxy）", None, "samsung", _SAMSUNG_PAGE, category="performance"),
    _claim("samsung-galaxy-s26-ultra", "cpu_cores", "CPU 核心", 8, "核", "samsung", _SAMSUNG_URL, category="performance"),
    _claim("samsung-galaxy-s26-ultra", "cpu_clock", "最高主频", 4.74, "GHz", "samsung", _SAMSUNG_URL, category="performance"),
    _claim("samsung-galaxy-s26-ultra", "battery", "电池容量", 5000, "mAh", "samsung", _SAMSUNG_URL, category="battery"),
    _claim("samsung-galaxy-s26-ultra", "charging_power", "需搭配的电源适配器", 60, "瓦", "samsung", _SAMSUNG_PAGE, category="battery"),
    _claim("samsung-galaxy-s26-ultra", "battery_life", "视频播放最长续航", 31, "小时", "samsung", _SAMSUNG_PAGE, category="battery"),
    _claim("samsung-galaxy-s26-ultra", "screen_material", "屏幕盖板", "Corning Gorilla Armor 2", None, "samsung", _SAMSUNG_PAGE, category="display"),
    _claim("samsung-galaxy-s26-ultra", "rear_camera", "后置摄像头", "2 亿像素广角 + 5000 万像素超广角 + 5000 万像素长焦 + 1000 万像素长焦", None, "samsung", _SAMSUNG_PAGE, category="camera"),
    _claim("samsung-galaxy-s26-ultra", "wifi", "Wi-Fi", "Wi-Fi 7", None, "samsung", _SAMSUNG_URL, category="connectivity"),
    _claim("samsung-galaxy-s26-ultra", "bluetooth", "蓝牙", "Bluetooth 6.0", None, "samsung", _SAMSUNG_URL, category="connectivity"),
    _claim("samsung-galaxy-s26-ultra", "nfc", "NFC", "支持", None, "samsung", _SAMSUNG_URL, category="connectivity"),
    _claim("samsung-galaxy-s26-ultra", "uwb", "UWB", "支持", None, "samsung", _SAMSUNG_URL, category="connectivity"),

    # Xiaomi 17
    _claim("xiaomi-17", "display_size", "屏幕尺寸", 6.3, "英寸", "xiaomi", _XIAOMI_17_URL, category="display"),
    _claim("xiaomi-17", "display_type", "屏幕类型", "CrystalRes OLED", None, "xiaomi", _XIAOMI_17_URL, category="display"),
    _claim("xiaomi-17", "resolution", "分辨率", "2656 × 1220", "像素", "xiaomi", _XIAOMI_17_URL, category="display"),
    _claim("xiaomi-17", "refresh_rate", "最高刷新率", 120, "Hz", "xiaomi", _XIAOMI_17_URL, category="display"),
    _claim("xiaomi-17", "touch_sampling", "触控采样率", 300, "Hz", "xiaomi", _XIAOMI_17_URL, category="display"),
    _claim("xiaomi-17", "peak_brightness", "多场景峰值亮度", 3500, "nit", "xiaomi", _XIAOMI_17_URL, category="display"),
    _claim("xiaomi-17", "dimensions", "尺寸", "151.1 × 71.8 × 8.06", "毫米", "xiaomi", _XIAOMI_17_URL, category="body"),
    _claim("xiaomi-17", "weight", "重量", 191, "克", "xiaomi", _XIAOMI_17_URL, category="body"),
    _claim("xiaomi-17", "water_resistance", "防尘抗水", "IP68", None, "xiaomi", _XIAOMI_17_URL, category="body"),
    _claim("xiaomi-17", "screen_material", "盖板玻璃", "Xiaomi Shield Glass", None, "xiaomi", _XIAOMI_17_URL, category="display"),
    _claim("xiaomi-17", "soc", "处理器", "第五代骁龙 8 至尊版", None, "xiaomi", _XIAOMI_17_URL, category="performance"),
    _claim("xiaomi-17", "cpu_clock", "最高主频", 4.6, "GHz", "xiaomi", _XIAOMI_17_URL, category="performance"),
    _claim("xiaomi-17", "process", "制程", "3nm", None, "xiaomi", _XIAOMI_17_URL, category="performance"),
    _claim("xiaomi-17", "ram", "运行内存", "12GB", None, "xiaomi", _XIAOMI_17_URL, category="memory"),
    _claim("xiaomi-17", "storage", "存储容量", "256GB / 512GB", None, "xiaomi", _XIAOMI_17_URL, category="memory"),
    _claim("xiaomi-17", "ram_type", "运行内存类型", "LPDDR5X", None, "xiaomi", _XIAOMI_17_URL, category="memory"),
    _claim("xiaomi-17", "storage_type", "存储类型", "UFS 4.1", None, "xiaomi", _XIAOMI_17_URL, category="memory"),
    _claim("xiaomi-17", "battery", "电池容量", 6330, "mAh", "xiaomi", _XIAOMI_17_URL, category="battery"),
    _claim("xiaomi-17", "charging_power", "有线快充", 100, "瓦", "xiaomi", _XIAOMI_17_URL, category="battery"),
    _claim("xiaomi-17", "wireless_charging", "无线快充", 50, "瓦", "xiaomi", _XIAOMI_17_URL, category="battery"),
    _claim("xiaomi-17", "charging_protocols", "快充协议", "QC3+ / QC3.0 / QC2.0 / PD3.0 / PD2.0", None, "xiaomi", _XIAOMI_17_URL, category="battery"),
    _claim("xiaomi-17", "rear_camera", "后置摄像头", "5000 万像素 Leica 三摄", None, "xiaomi", _XIAOMI_17_URL, category="camera"),
    _claim("xiaomi-17", "front_camera", "前置摄像头", "5000 万像素", None, "xiaomi", _XIAOMI_17_URL, category="camera"),
    _claim("xiaomi-17", "os", "操作系统", "Xiaomi HyperOS 3", None, "xiaomi", _XIAOMI_17_URL, category="software"),
    _claim("xiaomi-17", "usb", "USB", "USB 3.2 Gen 1（需支持该规格的数据线）", None, "xiaomi", _XIAOMI_17_URL, category="connectivity"),
    _claim("xiaomi-17", "wifi", "Wi-Fi", "Wi-Fi 7", None, "xiaomi", _XIAOMI_17_URL, category="connectivity"),
    _claim("xiaomi-17", "bluetooth", "蓝牙", "Bluetooth 6.0", None, "xiaomi", _XIAOMI_17_URL, category="connectivity"),
    _claim("xiaomi-17", "sim", "SIM 卡", "双 SIM（nano SIM + nano SIM / nano SIM + eSIM，依地区）", None, "xiaomi", _XIAOMI_17_URL, category="connectivity"),
    _claim("xiaomi-17", "nfc", "NFC", "支持", None, "xiaomi", _XIAOMI_17_URL, category="connectivity"),

    # Xiaomi 17 Ultra
    _claim("xiaomi-17-ultra", "display_size", "屏幕尺寸", 6.9, "英寸", "xiaomi", _XIAOMI_17_ULTRA_URL, category="display"),
    _claim("xiaomi-17-ultra", "display_type", "屏幕类型", "HyperRGB OLED", None, "xiaomi", _XIAOMI_17_ULTRA_URL, category="display"),
    _claim("xiaomi-17-ultra", "resolution", "分辨率", "2608 × 1200", "像素", "xiaomi", _XIAOMI_17_ULTRA_URL, category="display"),
    _claim("xiaomi-17-ultra", "refresh_rate", "最高刷新率", 120, "Hz", "xiaomi", _XIAOMI_17_ULTRA_URL, category="display"),
    _claim("xiaomi-17-ultra", "touch_sampling", "触控采样率", 300, "Hz", "xiaomi", _XIAOMI_17_ULTRA_URL, category="display"),
    _claim("xiaomi-17-ultra", "peak_brightness", "峰值亮度", 3500, "nit", "xiaomi", _XIAOMI_17_ULTRA_URL, category="display"),
    _claim("xiaomi-17-ultra", "dimensions", "尺寸", "162.9 × 77.6 × 8.29", "毫米", "xiaomi", _XIAOMI_17_ULTRA_URL, category="body"),
    _claim("xiaomi-17-ultra", "weight", "重量", 218.4, "克", "xiaomi", _XIAOMI_17_ULTRA_URL, category="body"),
    _claim("xiaomi-17-ultra", "water_resistance", "防尘抗水", "IP68", None, "xiaomi", _XIAOMI_17_ULTRA_URL, category="body"),
    _claim("xiaomi-17-ultra", "screen_material", "盖板玻璃", "Xiaomi Shield Glass 3.0", None, "xiaomi", _XIAOMI_17_ULTRA_URL, category="display"),
    _claim("xiaomi-17-ultra", "soc", "处理器", "第五代骁龙 8 至尊版", None, "xiaomi", _XIAOMI_17_ULTRA_URL, category="performance"),
    _claim("xiaomi-17-ultra", "ram", "运行内存", "16GB", None, "xiaomi", _XIAOMI_17_ULTRA_URL, category="memory"),
    _claim("xiaomi-17-ultra", "storage", "存储容量", "512GB / 1TB", None, "xiaomi", _XIAOMI_17_ULTRA_URL, category="memory"),
    _claim("xiaomi-17-ultra", "ram_type", "运行内存类型", "LPDDR5X", None, "xiaomi", _XIAOMI_17_ULTRA_URL, category="memory"),
    _claim("xiaomi-17-ultra", "storage_type", "存储类型", "UFS 4.1", None, "xiaomi", _XIAOMI_17_ULTRA_URL, category="memory"),
    _claim("xiaomi-17-ultra", "battery", "电池容量", 6000, "mAh", "xiaomi", _XIAOMI_17_ULTRA_URL, category="battery"),
    _claim("xiaomi-17-ultra", "charging_power", "有线快充", 90, "瓦", "xiaomi", _XIAOMI_17_ULTRA_URL, category="battery"),
    _claim("xiaomi-17-ultra", "wireless_charging", "无线快充", 50, "瓦", "xiaomi", _XIAOMI_17_ULTRA_URL, category="battery"),
    _claim("xiaomi-17-ultra", "charging_protocols", "快充协议", "QC3+ / QC3.0 / QC2.0 / PD3.0 / PD2.0 / 90W PPS", None, "xiaomi", _XIAOMI_17_ULTRA_URL, category="battery"),
    _claim("xiaomi-17-ultra", "rear_camera", "后置摄像头", "5000 万像素主摄 + 2 亿像素长焦 + 5000 万像素超广角", None, "xiaomi", _XIAOMI_17_ULTRA_URL, category="camera"),
    _claim("xiaomi-17-ultra", "front_camera", "前置摄像头", "5000 万像素", None, "xiaomi", _XIAOMI_17_ULTRA_URL, category="camera"),
    _claim("xiaomi-17-ultra", "os", "操作系统", "Xiaomi HyperOS 3", None, "xiaomi", _XIAOMI_17_ULTRA_URL, category="software"),
    _claim("xiaomi-17-ultra", "wifi", "Wi-Fi", "Wi-Fi 7", None, "xiaomi", _XIAOMI_17_ULTRA_URL, category="connectivity"),
    _claim("xiaomi-17-ultra", "bluetooth", "蓝牙", "Bluetooth 6.0", None, "xiaomi", _XIAOMI_17_ULTRA_URL, category="connectivity"),
    _claim("xiaomi-17-ultra", "sim", "SIM 卡", "双 SIM（nano SIM + nano SIM / nano SIM + eSIM，依地区）", None, "xiaomi", _XIAOMI_17_ULTRA_URL, category="connectivity"),
    _claim("xiaomi-17-ultra", "nfc", "NFC", "支持", None, "xiaomi", _XIAOMI_17_ULTRA_URL, category="connectivity"),

    # Chips
    _claim("apple-a19-pro", "cpu_cores", "CPU 核心", 6, "核", "apple", _APPLE_URL, category="performance"),
    _claim("apple-a19-pro", "gpu_cores", "GPU 核心", 6, "核", "apple", _APPLE_URL, category="performance"),
    _claim("apple-a19-pro", "neural_cores", "神经网络引擎核心", 16, "核", "apple", _APPLE_URL, category="performance"),
    _claim("qualcomm-snapdragon-8-elite-gen-5", "cpu_name", "CPU", "Qualcomm Oryon", None, "qualcomm", _QUALCOMM_URL, category="performance"),
    _claim("qualcomm-snapdragon-8-elite-gen-5", "cpu_clock", "最高主频", 4.74, "GHz", "qualcomm", _QUALCOMM_URL, category="performance"),
    _claim("qualcomm-snapdragon-8-elite-gen-5", "gpu", "GPU", "Qualcomm Adreno", None, "qualcomm", _QUALCOMM_URL, category="performance"),
    _claim("qualcomm-snapdragon-8-elite-gen-5", "npu", "AI 引擎", "Qualcomm AI Engine", None, "qualcomm", _QUALCOMM_URL, category="performance"),
    _claim("qualcomm-snapdragon-8-elite-gen-5", "modem", "基带", "Qualcomm X85 5G Modem-RF", None, "qualcomm", _QUALCOMM_URL, category="connectivity"),
    _claim("qualcomm-snapdragon-8-elite-gen-5", "wifi", "Wi-Fi", "Wi-Fi 6 / Wi-Fi 6E / Wi-Fi 7（FastConnect 7900）", None, "qualcomm", _QUALCOMM_URL, category="connectivity"),
    _claim("mediatek-dimensity-9500", "process", "制程", "3nm", None, "mediatek", _MEDIATEK_URL, category="performance"),
    _claim("mediatek-dimensity-9500", "cpu_cores", "CPU 核心", 8, "核", "mediatek", _MEDIATEK_URL, category="performance"),
    _claim("mediatek-dimensity-9500", "cpu_clock", "最高主频", 4.21, "GHz", "mediatek", _MEDIATEK_URL, category="performance"),
    _claim("mediatek-dimensity-9500", "gpu", "GPU", "Flagship G1-Ultra GPU", None, "mediatek", _MEDIATEK_URL, category="performance"),
    _claim("mediatek-dimensity-9500", "npu", "NPU", "第三代双 NPU", None, "mediatek", _MEDIATEK_URL, category="performance"),
    _claim("mediatek-dimensity-9500", "storage", "存储", "UFS 4.1", None, "mediatek", _MEDIATEK_URL, category="memory"),
]


REVIEWS = [
    {
        "id": "antutu-ranking",
        "product_slug": None,
        "source_id": "antutu",
        "title": "安兔兔手机性能排行榜",
        "url": "https://www.antutu.com/ranking/",
        "published_at": None,
        "score": None,
        "scale": None,
        "methodology": "第三方性能跑分入口；榜单按设备与版本变化，本站不镜像名次或分数。",
        "observed_at": OBSERVED_AT,
        "collection_mode": "link_only",
    },
    {
        "id": "dxomark-smartphones",
        "product_slug": None,
        "source_id": "dxomark",
        "title": "DXOMARK 智能手机评测",
        "url": "https://www.dxomark.com/smartphones/",
        "published_at": None,
        "score": None,
        "scale": None,
        "methodology": "第三方影像、屏幕等评测入口；V5/V6 等协议版本不同不可直接混比，本站不镜像分数。",
        "observed_at": OBSERVED_AT,
        "collection_mode": "link_only",
    },
    {
        "id": "socpk-chip-database",
        "product_slug": None,
        "source_id": "socpk",
        "title": "SOCPK 移动芯片资料库",
        "url": "https://www.socpk.com/",
        "published_at": None,
        "score": None,
        "scale": None,
        "methodology": "第三方芯片参数与分数资料；仅作交叉核验入口，数值以原页为准。",
        "observed_at": OBSERVED_AT,
        "collection_mode": "link_only",
    },
    {
        "id": "geekerwan-mobile-soc",
        "product_slug": None,
        "source_id": "geekerwan",
        "title": "极客湾移动芯片排行",
        "url": "https://www.geekerwan.com/",
        "published_at": None,
        "score": None,
        "scale": None,
        "methodology": "第三方测试口径、芯片名次与数值以原页面为准；本站只保留入口与核验时间，不镜像未授权榜单。",
        "observed_at": OBSERVED_AT,
        "collection_mode": "link_only",
    },
]


OFFERS = [
    {
        "id": "jd-iphone-17-pro",
        "product_slug": "iphone-17-pro",
        "channel_id": "jd",
        "channel": "京东",
        "label": "搜索商品与实时价格",
        "url": "https://search.jd.com/Search?keyword=iPhone%2017%20Pro",
        "price": None,
        "currency": "CNY",
        "region": "CN",
        "observed_at": None,
        "note": "未自动读取登录态或绕过反爬；不显示推测价格。",
    },
    {
        "id": "taobao-iphone-17-pro",
        "product_slug": "iphone-17-pro",
        "channel_id": "taobao",
        "channel": "淘宝",
        "label": "搜索商品与实时价格",
        "url": "https://s.taobao.com/search?q=iPhone%2017%20Pro",
        "price": None,
        "currency": "CNY",
        "region": "CN",
        "observed_at": None,
        "note": "未自动读取登录态或绕过反爬；不显示推测价格。",
    },
]


def _offer(product_slug: str, channel_id: str, query: str) -> dict:
    channel = "京东" if channel_id == "jd" else "淘宝"
    host = "search.jd.com/Search?keyword=" if channel_id == "jd" else "s.taobao.com/search?q="
    return {
        "id": f"{channel_id}-{product_slug}",
        "product_slug": product_slug,
        "channel_id": channel_id,
        "channel": channel,
        "label": "搜索商品与实时价格",
        "url": f"https://{host}{query}",
        "price": None,
        "currency": "CNY",
        "region": "CN",
        "observed_at": None,
        "note": "仅作购买入口；未读取登录态、验证码或反爬页面，不显示推测价格，不以商品页推断规格。",
    }


_OFFER_QUERIES = {
    "iphone-17-pro": "iPhone%2017%20Pro",
    "huawei-mate70": "HUAWEI%20Mate%2070",
    "oppo-find-x9-pro": "OPPO%20Find%20X9%20Pro",
    "vivo-x300-pro": "vivo%20X300%20Pro",
    "honor-magic8-pro": "荣耀%20Magic8%20Pro",
    "samsung-galaxy-s26-ultra": "Samsung%20Galaxy%20S26%20Ultra",
    "xiaomi-17": "Xiaomi%2017",
    "xiaomi-17-ultra": "Xiaomi%2017%20Ultra",
}

OFFERS = [
    _offer(slug, channel_id, query)
    for slug, query in _OFFER_QUERIES.items()
    for channel_id in ("jd", "taobao")
]


def _safe_https_url(value: str) -> bool:
    try:
        parsed = urlsplit(value)
    except (TypeError, ValueError):
        return False
    return (
        parsed.scheme == "https"
        and bool(parsed.hostname)
        and parsed.username is None
        and parsed.password is None
        and not any(character.isspace() for character in value)
    )


def product_index() -> dict[str, dict]:
    return {product["slug"]: product for product in PRODUCTS}


def source_index() -> dict[str, dict]:
    return {source["id"]: source for source in HARDWARE_SOURCES}


def resolve_spec_claims(claims: list[dict]) -> dict[str, dict]:
    """Resolve only official claims; expose conflicts instead of guessing."""
    resolved: dict[str, dict] = {}
    by_field: dict[str, list[dict]] = {}
    for claim in claims:
        by_field.setdefault(claim["field_key"], []).append(claim)
    for field_key, candidates in by_field.items():
        official = [
            claim for claim in candidates
            if claim.get("source_tier") in {"S0", "S1"}
            and claim.get("verification") == "official_page"
            and claim.get("value") is not None
        ]
        pool = official or [
            claim for claim in candidates if claim.get("value") is not None
        ]
        def normalized_value(claim: dict) -> tuple:
            value = claim.get("value")
            numeric = claim.get("numeric_value")
            if isinstance(numeric, (int, float)) and not isinstance(numeric, bool):
                return ("number", round(float(numeric), 6), claim.get("unit"))
            if isinstance(value, bool):
                return ("bool", value, claim.get("unit"))
            return ("text", str(value).strip(), claim.get("unit"))

        values = {normalized_value(claim) for claim in pool}
        if len(values) > 1:
            resolved[field_key] = {
                "field_key": field_key,
                "label": pool[0].get("label", field_key),
                "value": None,
                "unit": None,
                "status": "conflicted",
                "claims": candidates,
            }
        elif pool:
            winner = pool[0]
            resolved[field_key] = {
                "field_key": field_key,
                "label": winner.get("label", field_key),
                "value": winner.get("value"),
                "unit": winner.get("unit"),
                "status": "verified" if winner in official else "third_party_only",
                "source_id": winner.get("source_id"),
                "source_url": winner.get("source_url"),
                "observed_at": winner.get("observed_at"),
                "claims": candidates,
            }
    return resolved


def validate_catalog() -> None:
    products = product_index()
    sources = source_index()
    slugs: set[str] = set()
    source_ids: set[str] = set()
    for source in HARDWARE_SOURCES:
        if source["id"] in source_ids:
            raise ValueError(f"duplicate hardware source: {source['id']}")
        source_ids.add(source["id"])
        if source.get("collection_mode") not in {"curated", "link_only"}:
            raise ValueError(f"invalid collection mode: {source['id']}")
        if not _safe_https_url(source["url"]):
            raise ValueError(f"unsafe hardware source URL: {source['url']}")
    for product in PRODUCTS:
        if product["slug"] in slugs:
            raise ValueError(f"duplicate hardware product: {product['slug']}")
        slugs.add(product["slug"])
        if product["kind"] not in {"phone", "chip"}:
            raise ValueError(f"invalid hardware kind: {product['kind']}")
        if product["source_id"] not in sources:
            raise ValueError(f"unknown hardware source: {product['source_id']}")
        if sources[product["source_id"]].get("collection_mode") != "curated":
            raise ValueError(
                f"hardware product source must be curated: {product['slug']}"
            )
        if not _safe_https_url(product["source_url"]):
            raise ValueError(f"unsafe hardware URL: {product['source_url']}")
        if product.get("soc_slug") and product["soc_slug"] not in products:
            raise ValueError(f"unknown SoC relation: {product['soc_slug']}")
    for claim in SPEC_CLAIMS:
        if claim["product_slug"] not in products:
            raise ValueError(f"unknown claim product: {claim['product_slug']}")
        if claim["source_id"] not in sources:
            raise ValueError(f"unknown claim source: {claim['source_id']}")
        source = sources[claim["source_id"]]
        if (
            claim.get("source_tier") not in {"S0", "S1"}
            or claim.get("verification") != "official_page"
            or source.get("collection_mode") != "curated"
        ):
            raise ValueError(
                f"spec claim must come from a curated official source: "
                f"{claim['product_slug']}/{claim['field_key']}"
            )
        if not _safe_https_url(claim["source_url"]):
            raise ValueError(f"unsafe claim URL: {claim['source_url']}")
        if claim.get("value") is None:
            raise ValueError(f"missing claim value: {claim['product_slug']}/{claim['field_key']}")
        if isinstance(claim["value"], str) and any(
            marker in claim["value"]
            for marker in ("未提供", "未披露", "未知", "待定")
        ):
            raise ValueError(f"placeholder claim value: {claim['product_slug']}/{claim['field_key']}")
    review_ids: set[str] = set()
    for review in REVIEWS:
        if review["id"] in review_ids:
            raise ValueError(f"duplicate hardware review: {review['id']}")
        review_ids.add(review["id"])
        if review["source_id"] not in sources:
            raise ValueError(f"unknown review source: {review['source_id']}")
        if review.get("product_slug") and review["product_slug"] not in products:
            raise ValueError(f"unknown review product: {review['product_slug']}")
        if review.get("collection_mode") not in {"curated", "link_only"}:
            raise ValueError(f"invalid review collection mode: {review['id']}")
        if not _safe_https_url(review["url"]):
            raise ValueError(f"unsafe review URL: {review['url']}")
    offer_ids: set[str] = set()
    for offer in OFFERS:
        if offer["id"] in offer_ids:
            raise ValueError(f"duplicate hardware offer: {offer['id']}")
        offer_ids.add(offer["id"])
        if offer["product_slug"] not in products:
            raise ValueError(f"unknown offer product: {offer['product_slug']}")
        if offer["channel_id"] not in sources:
            raise ValueError(f"unknown offer channel: {offer['channel_id']}")
        if sources[offer["channel_id"]].get("collection_mode") != "link_only":
            raise ValueError(f"retail channel must be link-only: {offer['id']}")
        if offer.get("price") is not None:
            raise ValueError(f"retail offer price must stay unobserved: {offer['id']}")
        if not _safe_https_url(offer["url"]):
            raise ValueError(f"unsafe offer URL: {offer['url']}")


def build_hardware_snapshot() -> dict:
    validate_catalog()
    products = [dict(product) for product in PRODUCTS]
    specs_by_product: dict[str, list[dict]] = {}
    resolved_by_product: dict[str, dict] = {}
    reviews_by_product: dict[str, list[dict]] = {
        product["slug"]: [] for product in products
    }
    offers_by_product: dict[str, list[dict]] = {
        product["slug"]: [] for product in products
    }
    for claim in SPEC_CLAIMS:
        specs_by_product.setdefault(claim["product_slug"], []).append(dict(claim))
    for product in products:
        resolved_by_product[product["slug"]] = resolve_spec_claims(
            specs_by_product.get(product["slug"], [])
        )
    for review in REVIEWS:
        if review.get("product_slug"):
            reviews_by_product[review["product_slug"]].append(dict(review))
    for offer in OFFERS:
        offers_by_product[offer["product_slug"]].append(dict(offer))
    official_claims = [
        claim for claim in SPEC_CLAIMS
        if claim.get("source_tier") in {"S0", "S1"}
        and claim.get("verification") == "official_page"
        and claim.get("value") is not None
    ]
    resolved_values = [
        spec
        for specs in resolved_by_product.values()
        for spec in specs.values()
    ]
    return {
        "version": HARDWARE_VERSION,
        "generatedAt": datetime.now(timezone.utc).isoformat(timespec="seconds"),
        "observedAt": OBSERVED_AT,
        "products": products,
        "specClaimsByProduct": specs_by_product,
        "resolvedSpecsByProduct": resolved_by_product,
        "reviewsByProduct": reviews_by_product,
        "offersByProduct": offers_by_product,
        "reviews": [dict(review) for review in REVIEWS],
        "offers": [dict(offer) for offer in OFFERS],
        "sources": [dict(source) for source in HARDWARE_SOURCES],
        "dataStatus": {
            "status": "curated",
            "collectionMode": "curated",
            "verifiedClaims": sum(
                1 for spec in resolved_values if spec.get("status") == "verified"
            ),
            "conflictedClaims": sum(
                1 for spec in resolved_values if spec.get("status") == "conflicted"
            ),
            "thirdPartyOnlyClaims": sum(
                1 for spec in resolved_values if spec.get("status") == "third_party_only"
            ),
            "curatedClaims": len(official_claims),
            "products": len(products),
            "officialSources": sum(
                1 for source in HARDWARE_SOURCES if source.get("tier") == "S0"
            ),
            "linkOnlySources": sum(
                1 for source in HARDWARE_SOURCES
                if source.get("collection_mode") == "link_only"
            ),
        },
    }


if __name__ == "__main__":
    import json

    print(json.dumps(build_hardware_snapshot(), ensure_ascii=False, indent=2))
