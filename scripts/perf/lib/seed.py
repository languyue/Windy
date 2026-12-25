#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""按指定数量向 Windy 数据库批量生成测试数据。

数据主键统一以 perf- 开头，可安全识别与清理；重复生成前请加 --reset。
"""

import math
import sys
import time

from .db import (
    resolve_db_config,
    describe_db_config,
    connect,
    load_seed_context,
    count_perf_rows,
    reset_perf_data,
    analyze_tables,
    insert_batches,
)
from .stats import render_table

DAY = 24 * 60 * 60 * 1000

COLUMNS = {
    'iteration': [
        'iteration_id', 'name', 'description', 'start_time', 'end_time', 'status',
        'create_time', 'update_time', 'user_id', 'space_id',
    ],
    'demand': [
        'demand_id', 'parent_id', 'demand_name', 'demand_content', 'customer_value',
        'proposer_name', 'proposer', 'acceptor_name', 'acceptor', 'accept_time',
        'status', 'level', 'expect_time', 'start_time', 'workload', 'tag',
        'create_time', 'update_time', 'iteration_id', 'space_id',
    ],
    'bug': [
        'bug_id', 'parent_id', 'bug_name', 'environment', 'scene', 'replay_step',
        'expect_result', 'real_result', 'proposer_name', 'proposer', 'acceptor_name',
        'acceptor', 'start_time', 'tags', 'level', 'expect_time', 'status',
        'relation_id', 'create_time', 'update_time', 'iteration_id', 'space_id', 'workload',
    ],
    'test_case': [
        'test_case_id', 'author', 'service_id', 'test_case_name', 'description',
        'user_id', 'create_time', 'update_time', 'case_type',
    ],
    'feature_info': [
        'test_case_id', 'feature_id', 'feature_name', 'parent_id', 'feature_type',
        'status', 'create_time', 'update_time', 'sort_order', 'description',
    ],
    'task_info': [
        'task_id', 'user_id', 'service_id', 'test_case_id', 'task_name',
        'description', 'task_config', 'machines', 'create_time', 'update_time',
    ],
    'task_record': [
        'record_id', 'task_id', 'test_case_id', 'status', 'task_name', 'task_config',
        'machines', 'create_time', 'update_time', 'trigger_id', 'percent', 'type',
        'execute_user', 'user_id',
    ],
    'feature_history': [
        'history_id', 'feature_id', 'feature_name', 'record_id', 'execute_status',
        'create_time', 'update_time',
    ],
    'execute_record': [
        'execute_record_id', 'history_id', 'status', 'execute_result', 'execute_point_name',
        'execute_point_id', 'execute_type', 'test_stage', 'create_time', 'update_time',
    ],
    'pipeline_history': [
        'history_id', 'pipeline_id', 'service_id', 'scope', 'stage', 'pipeline_name',
        'branch', 'pipeline_status', 'executor', 'commit_id', 'commit_user',
        'commit_message', 'start_time', 'end_time', 'duration', 'trigger_type',
        'create_time', 'update_time',
    ],
    'node_record': [
        'node_id', 'record_id', 'history_id', 'code', 'record_result', 'status',
        'create_time', 'update_time',
    ],
    'dispatch_log': [
        'log_id', 'log_type', 'source_id', 'source_name', 'node_ip', 'log_status',
        'lock_version', 'source_record_id', 'create_time', 'update_time',
    ],
    'sub_dispatch_log': [
        'sub_task_id', 'sub_task_name', 'execute_id', 'execute_param', 'status',
        'log_id', 'client_ip', 'execute_type', 'update_time', 'create_time',
    ],
}

# 状态分布：全部为终态，避免 RUNNING(4) 触发 master 的恢复调度或运行中逻辑
DEMAND_STATUS = [(1, 12), (2, 8), (3, 25), (4, 20), (5, 22), (6, 5), (7, 4), (8, 4)]
BUG_STATUS = [(1, 15), (2, 25), (3, 20), (4, 8), (5, 22), (6, 10)]
ITERATION_STATUS = [(1, 15), (2, 45), (3, 20), (4, 20)]
PIPELINE_STATUS = [(1, 78), (2, 12), (3, 4), (6, 6)]
NODE_STATUS = [(1, 80), (2, 10), (3, 5), (5, 5)]
EXECUTE_STATUS = [(1, 84), (2, 10), (3, 3), (5, 3)]
FEATURE_HISTORY_STATUS = [(1, 82), (2, 12), (3, 3), (5, 3)]
TASK_RECORD_STATUS = [(1, 80), (2, 12), (3, 4), (6, 4)]

SALT = {
    'iteration_time': 101, 'iteration_status': 102,
    'demand_time': 201, 'demand_status': 202, 'demand_level': 203, 'demand_value': 204,
    'demand_expect': 205, 'demand_workload': 206, 'demand_tag': 207, 'demand_tag_pick': 208,
    'demand_update': 209, 'demand_iteration': 210, 'demand_parent': 211, 'demand_parent_pick': 212,
    'bug_time': 301, 'bug_status': 302, 'bug_env': 303, 'bug_tags': 304, 'bug_tag_pick': 305,
    'bug_level': 306, 'bug_expect': 307, 'bug_expect_days': 308, 'bug_relation': 309,
    'bug_update': 310, 'bug_iteration': 311, 'bug_workload': 312, 'bug_parent': 313, 'bug_parent_pick': 314,
    'test_case_time': 401,
    'feature_time': 501,
    'task_info_time': 601,
    'task_record_time': 701, 'task_record_status': 702, 'task_record_update': 703,
    'fh_time': 801, 'fh_feature': 802, 'fh_status': 803, 'fh_record': 804, 'fh_update': 805,
    'er_status': 901, 'er_jitter': 902, 'er_cost': 903, 'er_finish': 904,
    'ph_time': 1001, 'ph_status': 1002, 'ph_duration': 1003, 'ph_stage': 1004,
    'ph_branch': 1005, 'ph_trigger': 1006,
    'nr_status': 1101, 'nr_finish': 1102,
    'sdl_status': 1201,
}


def _imul32(a, b):
    return ((int(a) & 0xFFFFFFFF) * (int(b) & 0xFFFFFFFF)) & 0xFFFFFFFF


def hash32(x):
    x &= 0xFFFFFFFF
    x = _imul32(x ^ (x >> 16), 0x45d9f3b)
    x = _imul32(x ^ (x >> 16), 0x45d9f3b)
    return (x ^ (x >> 16)) & 0xFFFFFFFF


class DeterministicRandom:
    """确定性伪随机：同一 (seed, salt, n) 始终得到相同结果，保证关联表之间的时间/状态完全对齐。"""

    def __init__(self, seed):
        self.base = (int(seed) if seed else 0) & 0xFFFFFFFF

    def next(self, salt, n):
        mixed = (
            self.base
            ^ _imul32(salt or 1, 0x9e3779b1)
            ^ _imul32(n + 1, 0x85ebca6b)
        ) & 0xFFFFFFFF
        return hash32(mixed) / 4294967296.0

    def pick(self, salt, n, values):
        index = int(self.next(salt, n) * len(values))
        return values[min(len(values) - 1, index)]

    def weighted(self, salt, n, table):
        total = sum(weight for _, weight in table)
        roll = self.next(salt, n) * total
        for value, weight in table:
            roll -= weight
            if roll < 0:
                return value
        return table[-1][0]


class TimeAxis:
    def __init__(self, now, span_ms):
        self.now = now
        self.span_ms = span_ms

    def at(self, rand, salt, index, total):
        # index 越大时间越新，额外叠加少量抖动
        ratio = 1 if total <= 1 else index / (total - 1)
        base = self.now - self.span_ms + math.floor(ratio * self.span_ms * 0.95)
        jitter = math.floor(
            (rand.next(salt + 7, index) - 0.5) * min(self.span_ms * 0.01, 3 * DAY)
        )
        return min(self.now, max(self.now - self.span_ms, base + jitter))


def pad_num(value, width):
    return str(value).zfill(width)


def perf_id(prefix, index, width):
    return f'perf-{prefix}-{pad_num(index + 1, width)}'


def _get(args, name, default=None):
    return getattr(args, name, default)


def resolve_plan(args):
    numeric = [
        ('count', 'count'), ('iteration', 'iteration'), ('demand', 'demand'), ('bug', 'bug'),
        ('test_case', 'test-case'), ('feature', 'feature'), ('feature_history', 'feature-history'),
        ('execute_record', 'execute-record'), ('task_info', 'task-info'), ('task_record', 'task-record'),
        ('pipeline_history', 'pipeline-history'), ('node_record', 'node-record'),
        ('dispatch_log', 'dispatch-log'), ('sub_dispatch_log', 'sub-dispatch-log'),
    ]
    for attr, flag in numeric:
        value = _get(args, attr)
        if value is not None and value < 0:
            raise ValueError(f'参数 --{flag} 需要非负整数，收到: {value}')

    count_arg = _get(args, 'count')
    demand_arg = _get(args, 'demand')
    if count_arg is not None:
        base = count_arg
    elif demand_arg is not None:
        base = demand_arg
    else:
        base = 10000
    if base <= 0:
        raise ValueError('--count / --demand 必须大于 0')

    def pick(attr, fallback):
        value = _get(args, attr)
        return fallback if value is None else value

    plan = {
        'iteration': pick('iteration', max(1, min(base // 100, 500))),
        'demand': demand_arg if demand_arg is not None else base,
        'bug': pick('bug', int(base * 0.5)),
        'test_case': pick('test_case', max(1, min(int(base * 0.02), 500))),
        'feature': pick('feature', int(base * 0.5)),
        'task_record': pick('task_record', int(base * 0.1)),
        'feature_history': pick('feature_history', base * 2),
        'execute_record': pick('execute_record', base * 4),
        'pipeline_history': pick('pipeline_history', int(base * 0.1)),
    }
    plan['node_record'] = pick('node_record', plan['pipeline_history'] * 5)
    plan['dispatch_log'] = pick('dispatch_log', plan['pipeline_history'])
    plan['sub_dispatch_log'] = pick('sub_dispatch_log', plan['node_record'])
    plan['task_info'] = pick(
        'task_info',
        max(1, math.ceil(plan['task_record'] / 10)) if plan['task_record'] > 0 else 0,
    )

    validate_plan(plan)
    return plan


def validate_plan(plan):
    if plan['feature'] > 0 and plan['test_case'] <= 0:
        raise ValueError('生成用例(--feature)要求 --test-case > 0')
    if plan['feature_history'] > 0 and plan['feature'] <= 0:
        raise ValueError('生成用例执行历史(--feature-history)要求 --feature > 0')
    if plan['execute_record'] > 0 and plan['feature_history'] <= 0:
        raise ValueError('生成执行点记录(--execute-record)要求 --feature-history > 0')
    if plan['task_record'] > 0 and plan['task_info'] <= 0:
        raise ValueError('生成任务记录(--task-record)要求 --task-info > 0')
    if plan['node_record'] > 0 and plan['pipeline_history'] <= 0:
        raise ValueError('生成节点记录(--node-record)要求 --pipeline-history > 0')
    if plan['dispatch_log'] > 0 and plan['pipeline_history'] <= 0:
        raise ValueError('生成派发日志(--dispatch-log)要求 --pipeline-history > 0')
    if plan['sub_dispatch_log'] > 0 and plan['dispatch_log'] <= 0:
        raise ValueError('生成子任务日志(--sub-dispatch-log)要求 --dispatch-log > 0')
    if sum(plan.values()) <= 0:
        raise ValueError('生成计划为空，请检查各类数量参数')


PLAN_LABELS = [
    ('iteration', '迭代', 'iteration'),
    ('demand', '需求', 'demand'),
    ('bug', '缺陷', 'bug'),
    ('test_case', '用例集', 'test_case'),
    ('feature', '用例', 'feature_info'),
    ('feature_history', '用例执行历史', 'feature_history'),
    ('execute_record', '执行点记录', 'execute_record'),
    ('task_info', '任务定义', 'task_info'),
    ('task_record', '任务执行记录', 'task_record'),
    ('pipeline_history', '流水线执行历史', 'pipeline_history'),
    ('node_record', '流水线节点记录', 'node_record'),
    ('dispatch_log', '派发日志', 'dispatch_log'),
    ('sub_dispatch_log', '子任务日志', 'sub_dispatch_log'),
]


def print_plan(plan, options):
    rows = [['plan 键', '说明', 'MySQL 表', '数量']]
    total = 0
    for key, label, table in PLAN_LABELS:
        count = plan[key]
        total += count
        rows.append([key, label, table, f'{count:,}'])
    rows.append(['合计', '', '', f'{total:,}'])
    print('[seed] 生成计划（以 --count 为基准派生，可用单表参数覆盖）:')
    table_text = render_table(rows, [False, False, False, True])
    print('\n'.join('  ' + line for line in table_text.split('\n')))
    print(
        f"[seed] 选项: seed={options['seed']}, days={options['days']}, "
        f"batch={options['batch_size']}" + (', reset=true' if options['reset'] else '')
    )


def write_all(conn, ctx, plan, options):
    rand = DeterministicRandom(options['seed'])
    now = int(time.time() * 1000)
    span_ms = options['days'] * DAY
    times = TimeAxis(now, span_ms)
    p = plan

    def iteration_id(i):
        return perf_id('it', i, 6)

    def demand_id(i):
        return perf_id('dm', i, 7)

    def bug_id(i):
        return perf_id('bg', i, 7)

    def test_case_id(i):
        return perf_id('tc', i, 6)

    def feature_id(i):
        return perf_id('ft', i, 7)

    def feature_history_id(i):
        return perf_id('fh', i, 8)

    def execute_record_id(i):
        return perf_id('er', i, 9)

    def task_info_id(i):
        return perf_id('tk', i, 6)

    def task_record_id(i):
        return perf_id('tr', i, 8)

    def pipeline_history_id(i):
        return perf_id('ph', i, 8)

    def node_record_id(i):
        return perf_id('nr', i, 9)

    def node_id(i):
        return perf_id('nd', i, 4)

    def dispatch_log_id(i):
        return perf_id('dl', i, 8)

    def sub_task_id(i):
        return perf_id('st', i, 8)

    def iteration_ref(i, salt):
        if p['iteration'] > 0 and rand.next(salt, i) < 0.65:
            return iteration_id(i % p['iteration'])
        return None

    def parent_ref(i, salt_parent, salt_pick, id_factory):
        if i < 20 or rand.next(salt_parent, i) > 0.03:
            return None
        span = min(i, 200)
        parent_index = i - 1 - math.floor(rand.next(salt_pick, i) * span)
        return id_factory(parent_index)

    tc_count = p['test_case']
    feature_count = p['feature']

    def feature_meta(index):
        tc_idx = index % tc_count
        local_idx = index // tc_count
        return {'tc_idx': tc_idx, 'local_idx': local_idx, 'is_folder': local_idx % 10 == 0}

    def feature_name_of(index):
        assert_feature_context()
        meta = feature_meta(index)
        kind = '性能测试目录' if meta['is_folder'] else '性能测试用例'
        return f"{kind}-{pad_num(index + 1, 6)}"

    def assert_feature_context():
        if tc_count <= 0:
            raise ValueError('生成用例要求 --test-case > 0')

    def feature_history_feature_index(i):
        # 幂次倾斜：少量热点用例承接大部分执行历史，贴近真实使用并放大按用例查历史的压力
        r = rand.next(SALT['fh_feature'], i)
        idx = math.floor((r ** 2) * feature_count)
        return min(feature_count - 1, max(0, idx))

    def feature_history_time(hi):
        return times.at(rand, SALT['fh_time'], hi, max(1, p['feature_history']))

    def pipeline_history_time(hi):
        return times.at(rand, SALT['ph_time'], hi, max(1, p['pipeline_history']))

    def pipeline_history_status(hi):
        return rand.weighted(SALT['ph_status'], hi, PIPELINE_STATUS)

    def pipeline_history_duration(hi):
        return 30000 + math.floor(rand.next(SALT['ph_duration'], hi) * 1770000)

    def write_table(table, count, columns, build_row):
        if not count:
            print(f'  - {table}: 0（跳过）')
            return 0
        started = time.time()

        def wrapped(i):
            row = build_row(i)
            if len(row) != len(columns):
                raise ValueError(
                    f'{table} 第 {i} 行字段数({len(row)})与列定义({len(columns)})不一致'
                )
            return row

        last_percent = -1
        is_tty = sys.stdout.isatty()

        def on_progress(done, total):
            nonlocal last_percent
            if not is_tty:
                return
            percent = done * 100 // total
            if percent >= last_percent + 10 or done == total:
                last_percent = percent
                sys.stdout.write(f'\r  → {table}: {done:,}/{total:,} ({percent}%)    ')
                sys.stdout.flush()

        insert_batches(conn, table, columns, count, wrapped, options['batch_size'], on_progress)
        if is_tty:
            sys.stdout.write('\r' + ' ' * 72 + '\r')
        elapsed = (time.time() - started)
        print(f'  ✓ {table}: {count:,} 行 ({elapsed:.1f}s)')
        return count

    counts = {}

    def build_iteration(i):
        t = times.at(rand, SALT['iteration_time'], i, p['iteration'])
        return [
            iteration_id(i),
            f'性能测试迭代-{pad_num(i + 1, 4)}',
            f'性能测试迭代 {i + 1}',
            t,
            t + 14 * DAY,
            rand.weighted(SALT['iteration_status'], i, ITERATION_STATUS),
            t,
            t,
            ctx['user_id'],
            ctx['space_id'],
        ]

    counts['iteration'] = write_table('iteration', p['iteration'], COLUMNS['iteration'], build_iteration)

    def build_demand(i):
        t = times.at(rand, SALT['demand_time'], i, p['demand'])
        status = rand.weighted(SALT['demand_status'], i, DEMAND_STATUS)
        level = 1 + math.floor(rand.next(SALT['demand_level'], i) * 4)
        return [
            demand_id(i),
            parent_ref(i, SALT['demand_parent'], SALT['demand_parent_pick'], demand_id),
            f'性能测试需求-{pad_num(i + 1, 6)}',
            f'性能测试需求 {i + 1}：用于验证大数据量下需求列表分页、条件搜索与工作台聚合查询的性能表现。',
            rand.pick(SALT['demand_value'], i, ['降本增效', '稳定性提升', '用户体验', '交付效率']),
            ctx['user_name'],
            ctx['user_id'],
            ctx['user_name'],
            ctx['user_id'],
            t + 3600000 if status >= 2 else None,
            status,
            level,
            t + (1 + math.floor(rand.next(SALT['demand_expect'], i) * 30)) * DAY,
            t + 7200000 if status >= 3 else None,
            1 + math.floor(rand.next(SALT['demand_workload'], i) * 20),
            rand.pick(SALT['demand_tag_pick'], i, ['性能测试', '后端', '高优', '前端'])
            if rand.next(SALT['demand_tag'], i) < 0.6
            else None,
            t,
            t + math.floor(rand.next(SALT['demand_update'], i) * 5 * DAY),
            iteration_ref(i, SALT['demand_iteration']),
            ctx['space_id'],
        ]

    counts['demand'] = write_table('demand', p['demand'], COLUMNS['demand'], build_demand)

    def build_bug(i):
        t = times.at(rand, SALT['bug_time'], i, p['bug'])
        status = rand.weighted(SALT['bug_status'], i, BUG_STATUS)
        expect_time = (
            t + (1 + math.floor(rand.next(SALT['bug_expect_days'], i) * 14)) * DAY
            if rand.next(SALT['bug_expect'], i) < 0.85
            else None
        )
        return [
            bug_id(i),
            parent_ref(i, SALT['bug_parent'], SALT['bug_parent_pick'], bug_id),
            f'性能测试缺陷-{pad_num(i + 1, 6)}',
            rand.pick(SALT['bug_env'], i, ['test', 'staging', 'prod']),
            f'性能测试缺陷现象 {i + 1}：大数据量场景下列表加载缓慢。',
            '1. 进入对应列表页\n2. 翻页到大数据量区间\n3. 观察接口响应耗时',
            '页面应在可接受时间内返回并正确展示数据',
            f'实际响应耗时显著升高（样本 {i + 1}）',
            ctx['user_name'],
            ctx['user_id'],
            ctx['user_name'],
            ctx['user_id'],
            t + 3600000 if status >= 2 else None,
            rand.pick(SALT['bug_tag_pick'], i, ['性能', '回归', '阻塞'])
            if rand.next(SALT['bug_tags'], i) < 0.6
            else None,
            1 + math.floor(rand.next(SALT['bug_level'], i) * 4),
            expect_time,
            status,
            demand_id(i % p['demand']) if p['demand'] > 0 and rand.next(SALT['bug_relation'], i) < 0.6 else None,
            t,
            t + math.floor(rand.next(SALT['bug_update'], i) * 5 * DAY),
            iteration_ref(i, SALT['bug_iteration']),
            ctx['space_id'],
            1 + math.floor(rand.next(SALT['bug_workload'], i) * 10),
        ]

    counts['bug'] = write_table('bug', p['bug'], COLUMNS['bug'], build_bug)

    def build_test_case(i):
        t = times.at(rand, SALT['test_case_time'], i, p['test_case'])
        return [
            test_case_id(i),
            ctx['user_name'],
            ctx['service_id'],
            f'性能测试用例集-{pad_num(i + 1, 4)}',
            f'性能测试用例集 {i + 1}',
            ctx['user_id'],
            t,
            t,
            1,
        ]

    counts['test_case'] = write_table('test_case', p['test_case'], COLUMNS['test_case'], build_test_case)

    def build_feature(i):
        assert_feature_context()
        meta = feature_meta(i)
        t = times.at(rand, SALT['feature_time'], i, p['feature'])
        parent = None
        if not meta['is_folder']:
            group = meta['local_idx'] // 10
            parent = feature_id(group * 10 * tc_count + meta['tc_idx'])
        return [
            test_case_id(meta['tc_idx']),
            feature_id(i),
            feature_name_of(i),
            parent,
            2 if meta['is_folder'] else 1,
            1,
            t,
            t,
            meta['local_idx'] + 1,
            f'性能测试目录 {i + 1}' if meta['is_folder'] else f'性能测试用例 {i + 1}',
        ]

    counts['feature_info'] = write_table('feature_info', p['feature'], COLUMNS['feature_info'], build_feature)

    def build_feature_history(i):
        fi = feature_history_feature_index(i)
        t = feature_history_time(i)
        return [
            feature_history_id(i),
            feature_id(fi),
            feature_name_of(fi),
            task_record_id(i % p['task_record'])
            if p['task_record'] > 0 and rand.next(SALT['fh_record'], i) < 0.3
            else None,
            rand.weighted(SALT['fh_status'], i, FEATURE_HISTORY_STATUS),
            t,
            t + 1000 + math.floor(rand.next(SALT['fh_update'], i) * 60000),
        ]

    counts['feature_history'] = write_table(
        'feature_history', p['feature_history'], COLUMNS['feature_history'], build_feature_history
    )

    def build_execute_record(i):
        hi = i % p['feature_history']
        seq = i // p['feature_history']
        t = (
            feature_history_time(hi)
            + (seq + 1) * 1500
            + math.floor(rand.next(SALT['er_jitter'], i) * 500)
        )
        status = rand.weighted(SALT['er_status'], i, EXECUTE_STATUS)
        cost = 10 + math.floor(rand.next(SALT['er_cost'], i) * 2000)
        if status == 1:
            result = f'{{"success":true,"costMs":{cost},"message":"ok"}}'
        else:
            result = f'{{"success":false,"costMs":{cost},"message":"assert failed"}}'
        return [
            execute_record_id(i),
            feature_history_id(hi),
            status,
            result,
            f'执行点-{pad_num(seq + 1, 4)}',
            f'perf-ep-{pad_num(seq + 1, 4)}',
            1,
            1,
            t,
            t + 200 + math.floor(rand.next(SALT['er_finish'], i) * 1000),
        ]

    counts['execute_record'] = write_table(
        'execute_record', p['execute_record'], COLUMNS['execute_record'], build_execute_record
    )

    def build_task_info(i):
        t = times.at(rand, SALT['task_info_time'], i, p['task_info'])
        tc_ref = test_case_id(i % p['test_case']) if p['test_case'] > 0 else ''
        return [
            task_info_id(i),
            ctx['user_id'],
            ctx['service_id'],
            tc_ref,
            f'性能测试任务-{pad_num(i + 1, 4)}',
            f'性能测试任务 {i + 1}',
            f'{{"testCaseId":"{tc_ref}","env":"test"}}',
            '127.0.0.1',
            t,
            t,
        ]

    counts['task_info'] = write_table('task_info', p['task_info'], COLUMNS['task_info'], build_task_info)

    def build_task_record(i):
        t = times.at(rand, SALT['task_record_time'], i, p['task_record'])
        status = rand.weighted(SALT['task_record_status'], i, TASK_RECORD_STATUS)
        tk_idx = i % p['task_info'] if p['task_info'] > 0 else 0
        tc_ref = test_case_id(tk_idx % p['test_case']) if p['test_case'] > 0 else ''
        return [
            task_record_id(i),
            task_info_id(tk_idx),
            tc_ref,
            status,
            f'性能测试任务-{pad_num(tk_idx + 1, 4)}',
            f'{{"testCaseId":"{tc_ref}","env":"test"}}',
            '127.0.0.1',
            t,
            t + 60000 + math.floor(rand.next(SALT['task_record_update'], i) * 3600000),
            f'perf-tg-{pad_num(i + 1, 8)}',
            100 if status == 1 else 60,
            1,
            ctx['user_name'],
            ctx['user_id'],
        ]

    counts['task_record'] = write_table(
        'task_record', p['task_record'], COLUMNS['task_record'], build_task_record
    )

    def build_pipeline_history(i):
        t = pipeline_history_time(i)
        duration = pipeline_history_duration(i)
        return [
            pipeline_history_id(i),
            ctx['pipeline_id'],
            ctx['service_id'],
            ctx['pipeline_scope'],
            rand.pick(SALT['ph_stage'], i, [None, None, None, 'dev', 'staging', 'prod']),
            ctx['pipeline_name'],
            rand.pick(SALT['ph_branch'], i, ['main', 'main', 'main', 'develop', 'release/v1']),
            pipeline_history_status(i),
            ctx['user_name'],
            f'perf-commit-{pad_num(i + 1, 8)}',
            ctx['user_name'],
            f'性能测试提交 {i + 1}',
            t,
            t + duration,
            duration,
            1 + math.floor(rand.next(SALT['ph_trigger'], i) * 4),
            t,
            t + duration,
        ]

    counts['pipeline_history'] = write_table(
        'pipeline_history', p['pipeline_history'], COLUMNS['pipeline_history'], build_pipeline_history
    )

    def build_node_record(i):
        hi = i % p['pipeline_history']
        seq = i // p['pipeline_history']
        status = rand.weighted(SALT['nr_status'], i, NODE_STATUS)
        t = pipeline_history_time(hi) + seq * 30000
        return [
            node_id(seq),
            node_record_id(i),
            pipeline_history_id(hi),
            0 if status == 1 else 500,
            f'{{"node":{seq + 1},"message":"node finished"}}',
            status,
            t,
            t + 20000 + math.floor(rand.next(SALT['nr_finish'], i) * 5000),
        ]

    counts['node_record'] = write_table(
        'node_record', p['node_record'], COLUMNS['node_record'], build_node_record
    )

    def build_dispatch_log(i):
        hi = i % p['pipeline_history']
        t = pipeline_history_time(hi)
        return [
            dispatch_log_id(i),
            1,
            ctx['pipeline_id'],
            ctx['pipeline_name'],
            '127.0.0.1',
            pipeline_history_status(hi),
            0,
            pipeline_history_id(hi),
            t,
            t + pipeline_history_duration(hi),
        ]

    counts['dispatch_log'] = write_table(
        'dispatch_log', p['dispatch_log'], COLUMNS['dispatch_log'], build_dispatch_log
    )

    def build_sub_dispatch_log(i):
        li = i % p['dispatch_log']
        seq = i // p['dispatch_log']
        hi = li % p['pipeline_history']
        t = pipeline_history_time(hi) + seq * 30000
        return [
            sub_task_id(i),
            f'性能测试节点-{pad_num(seq + 1, 4)}',
            node_id(seq),
            '{}',
            rand.weighted(SALT['sdl_status'], i, NODE_STATUS),
            dispatch_log_id(li),
            '127.0.0.1',
            'BUILD',
            t + 20000,
            t,
        ]

    counts['sub_dispatch_log'] = write_table(
        'sub_dispatch_log', p['sub_dispatch_log'], COLUMNS['sub_dispatch_log'], build_sub_dispatch_log
    )

    return counts


def run_seed(args):
    plan = resolve_plan(args)
    options = {
        'batch_size': _get(args, 'batch', 1000),
        'days': _get(args, 'days', 180),
        'seed': _get(args, 'seed', 20260101),
        'reset': bool(_get(args, 'reset', False)),
    }
    if options['days'] <= 0:
        raise ValueError('--days 必须大于 0')
    if options['batch_size'] <= 0:
        raise ValueError('--batch 必须大于 0')

    print_plan(plan, options)
    if _get(args, 'dry_run', False):
        print('\n[seed] --dry-run：仅展示生成计划，不写入数据库')
        return {'dry_run': True, 'plan': plan}

    cfg = resolve_db_config(args)
    print(f"\n[seed] 连接 {describe_db_config(cfg)}")
    conn = connect(cfg)
    try:
        if cfg['dialect'] == 'sqlite':
            print('[seed] 提示: 当前为 SQLite 文件库，写入期间会与运行中的 Windy 争用单写锁；大数据量压测建议使用 MySQL。')
        if options['reset']:
            print('[seed] 清理已有 perf- 数据...')
            deleted = reset_perf_data(conn, log=print)
            print(f'[seed] 清理完成，共删除 {deleted:,} 行')

        total, detail = count_perf_rows(conn)
        if total > 0:
            detail_text = ', '.join(f'{table}={count:,}' for table, count in detail.items())
            raise RuntimeError(
                f'检测到已存在本工具生成的 perf- 数据（共 {total:,} 行：{detail_text}）。'
                '请加 --reset 先清理后重新生成，避免唯一键冲突。'
            )

        ctx, warnings = load_seed_context(conn)
        for warning in warnings:
            print(f'[seed] 警告: {warning}')
        print(
            f"[seed] 造数上下文: spaceId={ctx['space_id']} serviceId={ctx['service_id']} "
            f"pipelineId={ctx['pipeline_id']} userId={ctx['user_id']}"
        )
        if options['days'] > 7:
            print(
                f"[seed] 提示: 数据覆盖最近 {options['days']} 天；Windy 默认清理 168 小时前的历史"
                '（windy.clean.pipeline/feature/task），'
            )
            print(
                '        且每天 00:00 会硬删 7 天前的 dispatch_log。'
                '做大数据量测试前请调大清理阈值或停掉 master 的清理任务。'
            )

        print('\n[seed] 开始写入...')
        started = time.time()
        counts = write_all(conn, ctx, plan, options)
        total_rows = sum(counts.values())
        print(f'\n[seed] 完成：共写入 {total_rows:,} 行，耗时 {time.time() - started:.1f}s')
        print('[seed] 生成数据 ID 均以 perf- 开头；再次生成前请加 --reset，避免唯一键冲突。')

        if _get(args, 'analyze', False):
            print('[seed] 执行 ANALYZE TABLE...')
            analyze_tables(conn, [table for table, count in counts.items() if count > 0], log=print)
        else:
            print('[seed] 建议压测前执行 ANALYZE TABLE（或重新运行并加 --analyze），让优化器拿到最新统计信息。')
        return {'plan': plan, 'counts': counts, 'total_rows': total_rows}
    finally:
        conn.close()
