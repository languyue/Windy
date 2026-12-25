#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""百分位统计（线性插值，与 Excel PERCENTILE.INC / numpy 默认口径一致）
以及控制台表格渲染（中英文混排时按显示宽度对齐）。
"""

import math
import re

_WIDE_CHAR = re.compile(
    r'[\u1100-\u115F\u2E80-\uA4CF\uAC00-\uD7A3\uF900-\uFAFF\uFE30-\uFE6F\uFF00-\uFF60\uFFE0-\uFFE6]'
)


def percentile(sorted_asc, p):
    """p 为 0~1 的小数，输入必须已升序排序。"""
    size = len(sorted_asc)
    if size == 0:
        return 0.0
    if size == 1:
        return float(sorted_asc[0])
    rank = (size - 1) * p
    lower = math.floor(rank)
    upper = math.ceil(rank)
    if lower == upper:
        return float(sorted_asc[lower])
    weight = rank - lower
    return sorted_asc[lower] + (sorted_asc[upper] - sorted_asc[lower]) * weight


def summarize(latencies):
    if not latencies:
        return {'min': 0.0, 'avg': 0.0, 'p50': 0.0, 'p80': 0.0, 'p95': 0.0, 'p99': 0.0, 'max': 0.0}
    ordered = sorted(latencies)
    return {
        'min': ordered[0],
        'avg': sum(ordered) / len(ordered),
        'p50': percentile(ordered, 0.5),
        'p80': percentile(ordered, 0.8),
        'p95': percentile(ordered, 0.95),
        'p99': percentile(ordered, 0.99),
        'max': ordered[-1],
    }


def round_num(value, digits=2):
    factor = 10 ** digits
    return math.floor(value * factor + 0.5) / factor


def visible_width(text):
    width = 0
    for ch in str(text):
        width += 2 if _WIDE_CHAR.match(ch) else 1
    return width


def _pad_cell(text, width, align_right):
    value = str(text)
    spaces = ' ' * max(0, width - visible_width(value))
    return spaces + value if align_right else value + spaces


def render_table(rows, align_right=None):
    """rows 首行为表头；align_right 为每列是否右对齐。"""
    if not rows:
        return ''
    column_count = len(rows[0])
    align = list(align_right or [])
    widths = [0] * column_count
    for row in rows:
        for c in range(column_count):
            widths[c] = max(widths[c], visible_width(row[c]))
    lines = []
    for row in rows:
        cells = [
            _pad_cell(row[c], widths[c], bool(align[c]) if c < len(align) else False)
            for c in range(column_count)
        ]
        lines.append(re.sub(r'\s+$', '', '  '.join(cells)))
    return '\n'.join(lines)


def format_ms(value):
    if value is None:
        return '-'
    try:
        number = float(value)
    except (TypeError, ValueError):
        return '-'
    if not math.isfinite(number):
        return '-'
    if number >= 10000:
        return str(int(math.floor(number + 0.5)))
    if number >= 1000:
        return '%.0f' % number
    return '%.1f' % number
