#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""按功能维度对 Windy 接口压测，统计 p50 / p80 / p95 / p99 等指标。

- 通过真实接口自动发现压测样本 ID（不直连数据库）
- 每个功能先串行预热，再按 concurrency 并发执行 iterations 次请求
- 成功判定：HTTP 2xx 且业务码为 Common.000000
- 分位数使用线性插值（PERCENTILE.INC 口径）
"""

import csv
import datetime
import io
import json
import os
import secrets
import socket
import threading
import time
import urllib.error
import urllib.parse
import urllib.request

from .stats import summarize, round_num, render_table, format_ms

SUCCESS_CODE = 'Common.000000'
TRACE_HEADER = 'REQUEST-TRACE-ID'

# 压测直连目标，显式禁用系统代理（避免代理转发/超时干扰测量）
_OPENER = urllib.request.build_opener(urllib.request.ProxyHandler({}))


def encode(value):
    return urllib.parse.quote(str(value), safe='')


def pick_by(index, values):
    return values[index % len(values)]


def get_request(path):
    return {'method': 'GET', 'path': path}


def _decode_json(raw):
    if not raw:
        return None
    try:
        return json.loads(raw.decode('utf-8', errors='replace'))
    except Exception:
        return None


def _biz_code(payload):
    if isinstance(payload, dict) and payload.get('code') is not None:
        return str(payload.get('code'))
    return ''


def _biz_message(payload):
    if isinstance(payload, dict):
        return str(payload.get('message') or payload.get('msg') or '')
    return ''


def _timeout_result(elapsed_ms, timeout_ms):
    return {
        'ok': False,
        'ms': elapsed_ms,
        'status': 0,
        'code': 'TIMEOUT',
        'message': f'请求超时（{timeout_ms}ms）',
        'json': None,
    }


def perform_request(base_url, req, token, timeout_ms):
    """发起一次 HTTP 请求并计时（ms，含读取响应体）。"""
    method = req.get('method', 'GET')
    url = base_url + req['path']
    headers = {TRACE_HEADER: secrets.token_hex(16)}
    if token:
        headers['Authorization'] = 'Bearer ' + token
    body = None
    if req.get('body') is not None:
        body = json.dumps(req['body']).encode('utf-8')
        headers['Content-Type'] = 'application/json'
    request = urllib.request.Request(url, data=body, headers=headers, method=method)
    started = time.perf_counter()
    try:
        with _OPENER.open(request, timeout=timeout_ms / 1000.0) as response:
            raw = response.read()
            status = response.status
        elapsed = (time.perf_counter() - started) * 1000.0
        payload = _decode_json(raw)
        biz_code = _biz_code(payload)
        ok = 200 <= status < 300 and (biz_code == '' or biz_code == SUCCESS_CODE)
        return {
            'ok': ok,
            'ms': elapsed,
            'status': status,
            'code': biz_code or f'HTTP_{status}',
            'message': _biz_message(payload),
            'json': payload,
        }
    except urllib.error.HTTPError as error:
        elapsed = (time.perf_counter() - started) * 1000.0
        raw = b''
        try:
            raw = error.read()
        except Exception:
            pass
        payload = _decode_json(raw)
        biz_code = _biz_code(payload)
        return {
            'ok': False,
            'ms': elapsed,
            'status': error.code,
            'code': biz_code or f'HTTP_{error.code}',
            'message': _biz_message(payload) or str(error.reason or error),
            'json': payload,
        }
    except (TimeoutError, socket.timeout):
        elapsed = (time.perf_counter() - started) * 1000.0
        return _timeout_result(elapsed, timeout_ms)
    except urllib.error.URLError as error:
        elapsed = (time.perf_counter() - started) * 1000.0
        reason = error.reason
        if isinstance(reason, (TimeoutError, socket.timeout)):
            return _timeout_result(elapsed, timeout_ms)
        return {
            'ok': False,
            'ms': elapsed,
            'status': 0,
            'code': 'NETWORK',
            'message': str(reason or error),
            'json': None,
        }
    except Exception as error:
        elapsed = (time.perf_counter() - started) * 1000.0
        if isinstance(error, (TimeoutError, socket.timeout)):
            return _timeout_result(elapsed, timeout_ms)
        return {
            'ok': False,
            'ms': elapsed,
            'status': 0,
            'code': 'NETWORK',
            'message': str(error),
            'json': None,
        }


def login(opts):
    res = perform_request(
        opts['base_url'],
        {
            'method': 'POST',
            'path': '/v1/devops/user/login',
            'body': {'userName': opts['user'], 'password': opts['password']},
        },
        None,
        opts['timeout_ms'],
    )
    payload = res.get('json')
    data = payload.get('data') if isinstance(payload, dict) else None
    if not res['ok'] or not isinstance(data, dict) or not data.get('token'):
        message = res.get('message') or '未返回 token'
        raise RuntimeError(
            f"登录失败（HTTP {res['status']}，code={res['code']}）：{message}；请检查 --user / --password"
        )
    if data.get('mfaRequired'):
        raise RuntimeError('账号开启了 MFA（两步验证），无法用脚本直接登录')
    return {
        'token': data['token'],
        'password_reset_required': bool(data.get('passwordResetRequired')),
    }


def ids_from(payload, field, limit):
    if isinstance(payload, list):
        items = payload
    elif isinstance(payload, dict) and isinstance(payload.get('data'), list):
        items = payload['data']
    else:
        items = []
    ids = []
    for item in items:
        if isinstance(item, dict):
            value = item.get(field)
            if value is not None and value != '':
                text = str(value)
                if text not in ids:
                    ids.append(text)
        if len(ids) >= limit:
            break
    return ids


def collect_feature_ids(tree, limit):
    items = []
    all_ids = []
    queue = list(tree) if isinstance(tree, list) else []
    while queue and (len(items) < limit or len(all_ids) < limit):
        node = queue.pop(0)
        if not isinstance(node, dict):
            continue
        fid = str(node['featureId']) if node.get('featureId') else ''
        if fid:
            if fid not in all_ids:
                all_ids.append(fid)
            if node.get('featureType') == 1 and fid not in items:
                items.append(fid)
        children = node.get('children')
        if isinstance(children, list):
            queue.extend(children)
    return {'items': items[:limit], 'all': all_ids[:limit]}


def discover_context(opts, token):
    """通过真实接口自动发现压测所需的样本 ID，不依赖直连数据库。"""
    ctx = {
        'space_id': None,
        'service_id': None,
        'pipeline_id': None,
        'iteration_ids': [],
        'demand_ids': [],
        'bug_ids': [],
        'test_case_ids': [],
        'feature_ids': [],
        'hot_feature_ids': [],
        'feature_history_ids': [],
        'task_record_ids': [],
        'pipeline_history_ids': [],
    }

    def get(path):
        res = perform_request(opts['base_url'], get_request(path), token, opts['timeout_ms'])
        if not res['ok']:
            return None
        payload = res.get('json')
        if isinstance(payload, dict) and 'data' in payload:
            return payload['data']
        return None

    spaces = get('/v1/devops/spaces')
    space_ids = ids_from(spaces, 'spaceId', 1)
    ctx['space_id'] = space_ids[0] if space_ids else None
    if ctx['space_id']:
        iterations = get(f"/v1/devops/{encode(ctx['space_id'])}/iterations")
        ctx['iteration_ids'] = ids_from(iterations, 'iterationId', 20)
        demands = get(f"/v1/devops/demands?page=1&size=20&spaceId={encode(ctx['space_id'])}")
        ctx['demand_ids'] = ids_from(demands, 'demandId', 20)
        bugs = get(f"/v1/devops/bugs?page=1&size=20&spaceId={encode(ctx['space_id'])}")
        ctx['bug_ids'] = ids_from(bugs, 'bugId', 20)

    services = get('/v1/devops/services')
    service_ids = ids_from(services, 'serviceId', 1)
    ctx['service_id'] = service_ids[0] if service_ids else None
    if ctx['service_id']:
        cases = get(f"/v1/devops/feature/{encode(ctx['service_id'])}/cases?page=1&pageSize=20")
        ctx['test_case_ids'] = ids_from(cases, 'testCaseId', 10)
        pipelines = get(f"/v1/devops/pipeline/{encode(ctx['service_id'])}/list")
        pipeline_ids = ids_from(pipelines, 'pipelineId', 1)
        ctx['pipeline_id'] = pipeline_ids[0] if pipeline_ids else None
        histories = get(
            f"/v1/devops/pipeline/histories?serviceId={encode(ctx['service_id'])}"
            '&stage=dev&page=1&size=20'
        )
        ctx['pipeline_history_ids'] = ids_from(histories, 'historyId', 20)
        if not ctx['pipeline_history_ids']:
            histories = get(
                f"/v1/devops/pipeline/histories?serviceId={encode(ctx['service_id'])}&page=1&size=20"
            )
            ctx['pipeline_history_ids'] = ids_from(histories, 'historyId', 20)

    for tc_id in ctx['test_case_ids'][:5]:
        if len(ctx['feature_ids']) >= 40:
            break
        tree = get(f'/v1/devops/{encode(tc_id)}/tree/features')
        collected = collect_feature_ids(tree, 40)
        ids = collected['items'] if collected['items'] else collected['all']
        if not ids:
            flat = get(f'/v1/devops/{encode(tc_id)}/features')
            ids = ids_from(flat, 'featureId', 40)
        for fid in ids:
            if fid not in ctx['feature_ids']:
                ctx['feature_ids'].append(fid)
            if len(ctx['feature_ids']) >= 40:
                break

    for feature_id in ctx['feature_ids'][:15]:
        if len(ctx['hot_feature_ids']) >= 3 and len(ctx['feature_history_ids']) >= 20:
            break
        histories = get(f'/v1/devops/feature/{encode(feature_id)}/histories')
        ids = ids_from(histories, 'historyId', 20)
        if not ids:
            continue
        ctx['hot_feature_ids'].append(feature_id)
        for hid in ids:
            if len(ctx['feature_history_ids']) < 30 and hid not in ctx['feature_history_ids']:
                ctx['feature_history_ids'].append(hid)

    records = get('/v1/devops/feature/task/records?page=1&size=20')
    ctx['task_record_ids'] = ids_from(records, 'recordId', 20)
    return ctx


def need_space(ctx):
    return True if ctx.get('space_id') else '缺少 spaceId 样本'


def need_service(ctx):
    return True if ctx.get('service_id') else '缺少 serviceId 样本'


def _need_list(key, label):
    def resolve(ctx):
        return True if ctx.get(key) else f'缺少 {label} 样本'

    return resolve


FEATURES = [
    {
        'key': 'demand.list',
        'name': '需求列表分页',
        'group': '需求',
        'resolve': need_space,
        'request': lambda ctx, i: get_request(
            f"/v1/devops/demands?page={pick_by(i, [1, 2, 3])}&size=20&spaceId={encode(ctx['space_id'])}"
        ),
    },
    {
        'key': 'demand.search',
        'name': '需求名称搜索',
        'group': '需求',
        'resolve': need_space,
        'request': lambda ctx, i: get_request(
            f"/v1/devops/demands?page={pick_by(i, [1, 2])}&size=20&spaceId={encode(ctx['space_id'])}"
            f"&name={encode(pick_by(i, ['性能测试', '性能测试需求-0001', '性能']))}"
        ),
    },
    {
        'key': 'demand.detail',
        'name': '需求详情',
        'group': '需求',
        'resolve': _need_list('demand_ids', 'demandId（需求列表为空）'),
        'request': lambda ctx, i: get_request(
            f"/v1/devops/demands/{encode(pick_by(i, ctx['demand_ids']))}"
        ),
    },
    {
        'key': 'bug.list',
        'name': '缺陷列表分页',
        'group': '缺陷',
        'resolve': need_space,
        'request': lambda ctx, i: get_request(
            f"/v1/devops/bugs?page={pick_by(i, [1, 2, 3])}&size=20&spaceId={encode(ctx['space_id'])}"
        ),
    },
    {
        'key': 'bug.detail',
        'name': '缺陷详情',
        'group': '缺陷',
        'resolve': _need_list('bug_ids', 'bugId（缺陷列表为空）'),
        'request': lambda ctx, i: get_request(
            f"/v1/devops/bugs/{encode(pick_by(i, ctx['bug_ids']))}"
        ),
    },
    {
        'key': 'iteration.list',
        'name': '迭代列表',
        'group': '迭代',
        'resolve': need_space,
        'request': lambda ctx, i: get_request(f"/v1/devops/{encode(ctx['space_id'])}/iterations"),
    },
    {
        'key': 'iteration.statistic',
        'name': '迭代统计',
        'group': '迭代',
        'resolve': _need_list('iteration_ids', 'iterationId（迭代列表为空）'),
        'request': lambda ctx, i: get_request(
            f"/v1/devops/iterations/{encode(pick_by(i, ctx['iteration_ids']))}/statistic"
        ),
    },
    {
        'key': 'workitem.list',
        'name': '工作台工作项列表',
        'group': '工作台',
        'resolve': need_space,
        'request': lambda ctx, i: get_request(
            f"/v1/devops/work-items?type={pick_by(i, ['story', 'bug'])}&scope=all"
            f"&spaceId={encode(ctx['space_id'])}&page=1&size=10&sortBy=expectTime&sortOrder=asc"
        ),
    },
    {
        'key': 'workitem.counts',
        'name': '工作台角标统计',
        'group': '工作台',
        'resolve': need_space,
        'request': lambda ctx, i: get_request(
            f"/v1/devops/work-items/counts?type={pick_by(i, ['story', 'bug'])}"
            f"&spaceId={encode(ctx['space_id'])}"
        ),
    },
    {
        'key': 'workitem.groupCounts',
        'name': '工作台分组计数',
        'group': '工作台',
        'resolve': need_space,
        'request': lambda ctx, i: get_request(
            f"/v1/devops/work-items/group-counts?type={pick_by(i, ['story', 'bug'])}&scope=all"
            f"&spaceId={encode(ctx['space_id'])}&groupBy=space"
        ),
    },
    {
        'key': 'testcase.list',
        'name': '用例集列表',
        'group': '用例',
        'resolve': need_service,
        'request': lambda ctx, i: get_request(
            f"/v1/devops/feature/{encode(ctx['service_id'])}/cases?page={pick_by(i, [1, 2, 3])}&pageSize=20"
        ),
    },
    {
        'key': 'feature.tree',
        'name': '用例树',
        'group': '用例',
        'resolve': _need_list('test_case_ids', 'testCaseId（用例集为空）'),
        'request': lambda ctx, i: get_request(
            f"/v1/devops/{encode(pick_by(i, ctx['test_case_ids']))}/tree/features"
        ),
    },
    {
        'key': 'feature.detail',
        'name': '用例详情',
        'group': '用例',
        'resolve': _need_list('feature_ids', 'featureId（用例为空）'),
        'request': lambda ctx, i: get_request(
            f"/v1/devops/feature/{encode(pick_by(i, ctx['feature_ids']))}"
        ),
    },
    {
        'key': 'feature.histories',
        'name': '用例执行历史',
        'group': '用例',
        'resolve': _need_list('feature_ids', 'featureId（用例为空）'),
        'request': lambda ctx, i: get_request(
            f"/v1/devops/feature/{encode(pick_by(i, ctx['hot_feature_ids'] or ctx['feature_ids']))}/histories"
        ),
    },
    {
        'key': 'feature.records',
        'name': '执行点记录明细',
        'group': '用例',
        'resolve': _need_list('feature_history_ids', 'featureHistoryId（用例执行历史为空）'),
        'request': lambda ctx, i: get_request(
            f"/v1/devops/feature/{encode(pick_by(i, ctx['feature_history_ids']))}/records"
        ),
    },
    {
        'key': 'task.list',
        'name': '任务列表',
        'group': '用例',
        'resolve': need_service,
        'request': lambda ctx, i: get_request(
            f"/v1/devops/feature/tasks?page=1&size=20&serviceId={encode(ctx['service_id'])}"
        ),
    },
    {
        'key': 'task.records',
        'name': '任务执行记录列表',
        'group': '用例',
        'resolve': lambda ctx: True,
        'request': lambda ctx, i: get_request(
            f"/v1/devops/feature/task/records?page={pick_by(i, [1, 2, 3, 4, 5])}&size=10"
        ),
    },
    {
        'key': 'task.recordDetail',
        'name': '任务执行记录详情',
        'group': '用例',
        'resolve': _need_list('task_record_ids', 'taskRecordId（当前账号下无任务执行记录）'),
        'request': lambda ctx, i: get_request(
            f"/v1/devops/feature/task/record/{encode(pick_by(i, ctx['task_record_ids']))}"
        ),
    },
    {
        'key': 'pipeline.list',
        'name': '流水线列表',
        'group': '流水线',
        'resolve': need_service,
        'request': lambda ctx, i: get_request(
            f"/v1/devops/pipeline/{encode(ctx['service_id'])}/list"
        ),
    },
    {
        'key': 'pipeline.histories',
        'name': '流水线执行历史列表',
        'group': '流水线',
        'resolve': need_service,
        'request': lambda ctx, i: get_request(
            f"/v1/devops/pipeline/histories?serviceId={encode(ctx['service_id'])}&stage=dev"
            f"&page={pick_by(i, [1, 2, 3, 4, 5])}&size=10"
        ),
    },
    {
        'key': 'pipeline.historyStatus',
        'name': '流水线执行状态',
        'group': '流水线',
        'resolve': _need_list('pipeline_history_ids', 'pipelineHistoryId（流水线执行历史为空）'),
        'request': lambda ctx, i: get_request(
            f"/v1/devops/pipeline/histories/{encode(pick_by(i, ctx['pipeline_history_ids']))}/status"
        ),
    },
    {
        'key': 'pipeline.historyDetail',
        'name': '流水线历史详情',
        'group': '流水线',
        'resolve': _need_list('pipeline_history_ids', 'pipelineHistoryId（流水线执行历史为空）'),
        'request': lambda ctx, i: get_request(
            f"/v1/devops/pipeline/history/{encode(pick_by(i, ctx['pipeline_history_ids']))}"
        ),
    },
]


def select_features(arg):
    if not arg or arg == 'all':
        return list(FEATURES)
    tokens = [token.strip() for token in str(arg).split(',') if token.strip()]
    selected = [
        feature
        for feature in FEATURES
        if feature['key'] in tokens or feature['group'] in tokens
    ]
    if not selected:
        raise ValueError(f'未找到匹配的功能: {arg}（可用 --list 查看全部功能 key）')
    return selected


def list_features():
    rows = [['功能 key', '功能名称', '分组']]
    for feature in FEATURES:
        rows.append([feature['key'], feature['name'], feature['group']])
    print(render_table(rows, [False, False, False]))


def run_feature(feature, ctx, token, opts):
    # 预热：串行发送，避免冷连接/JIT 影响正式样本
    for i in range(opts['warmup']):
        perform_request(opts['base_url'], feature['request'](ctx, i), token, opts['timeout_ms'])

    total = opts['iterations']
    outcomes = [None] * total
    cursor = 0
    lock = threading.Lock()
    wall_start = time.perf_counter()
    worker_count = max(1, min(opts['concurrency'], total))

    def worker():
        nonlocal cursor
        while True:
            with lock:
                index = cursor
                cursor += 1
            if index >= total:
                return
            req = feature['request'](ctx, index)
            started = time.perf_counter()
            res = perform_request(opts['base_url'], req, token, opts['timeout_ms'])
            elapsed_ms = (time.perf_counter() - started) * 1000.0
            outcomes[index] = {
                'ms': elapsed_ms,
                'ok': res['ok'],
                'status': res['status'],
                'code': res['code'],
                'message': res['message'],
                'path': req['path'],
            }

    threads = [threading.Thread(target=worker) for _ in range(worker_count)]
    for thread in threads:
        thread.start()
    for thread in threads:
        thread.join()
    wall_ms = (time.perf_counter() - wall_start) * 1000.0

    stats = summarize([item['ms'] for item in outcomes])
    success = sum(1 for item in outcomes if item['ok'])
    failure = total - success
    slowest = [
        {
            'path': item['path'],
            'ms': round_num(item['ms'], 2),
            'status': item['status'],
            'code': item['code'],
        }
        for item in sorted(outcomes, key=lambda item: item['ms'], reverse=True)[: opts['slowest']]
    ]
    failures = []
    seen = set()
    for item in outcomes:
        if item['ok']:
            continue
        key = (item['status'], item['code'], item['message'])
        if key in seen:
            continue
        seen.add(key)
        failures.append(
            {
                'path': item['path'],
                'status': item['status'],
                'code': item['code'],
                'message': item['message'],
            }
        )
        if len(failures) >= 5:
            break

    return {
        'key': feature['key'],
        'name': feature['name'],
        'group': feature['group'],
        'status': 'ok',
        'requests': total,
        'success': success,
        'failure': failure,
        'successRate': success / total if total else 0,
        'wallMs': round_num(wall_ms, 2),
        'qps': round_num(total / (wall_ms / 1000.0), 2) if wall_ms > 0 else 0,
        'latencyMs': {
            'min': round_num(stats['min'], 2),
            'avg': round_num(stats['avg'], 2),
            'p50': round_num(stats['p50'], 2),
            'p80': round_num(stats['p80'], 2),
            'p95': round_num(stats['p95'], 2),
            'p99': round_num(stats['p99'], 2),
            'max': round_num(stats['max'], 2),
        },
        'slowest': slowest,
        'failures': failures,
    }


def build_report(opts, ctx, results):
    measured = [item for item in results if item.get('status') == 'ok']
    total_requests = sum(item['requests'] for item in measured)
    total_failures = sum(item['failure'] for item in measured)
    return {
        'generatedAt': datetime.datetime.now(datetime.timezone.utc).isoformat().replace('+00:00', 'Z'),
        'baseUrl': opts['base_url'],
        'user': opts['user'],
        'concurrency': opts['concurrency'],
        'iterations': opts['iterations'],
        'warmup': opts['warmup'],
        'timeoutMs': opts['timeout_ms'],
        'metricDefinitions': {
            'latency': '单次 HTTP 请求端到端耗时（毫秒，含读取响应体）',
            'percentile': '线性插值（PERCENTILE.INC 口径）',
            'success': f'HTTP 2xx 且业务码为 {SUCCESS_CODE}',
        },
        'summary': {
            'features': len(results),
            'measured': len(measured),
            'skipped': len(results) - len(measured),
            'requests': total_requests,
            'failures': total_failures,
            'successRate': round_num((total_requests - total_failures) / total_requests, 4)
            if total_requests
            else 0,
        },
        'context': {
            'spaceId': ctx.get('space_id'),
            'serviceId': ctx.get('service_id'),
            'pipelineId': ctx.get('pipeline_id'),
            'samples': {
                'iterations': len(ctx['iteration_ids']),
                'demands': len(ctx['demand_ids']),
                'bugs': len(ctx['bug_ids']),
                'testCases': len(ctx['test_case_ids']),
                'features': len(ctx['feature_ids']),
                'featureHistories': len(ctx['feature_history_ids']),
                'taskRecords': len(ctx['task_record_ids']),
                'pipelineHistories': len(ctx['pipeline_history_ids']),
            },
        },
        'features': results,
    }


def render_console_report(report):
    measured = [item for item in report['features'] if item.get('status') == 'ok']
    skipped = [item for item in report['features'] if item.get('status') != 'ok']
    lines = []
    if measured:
        rows = [[
            '功能 key', '功能', '请求', '失败', '成功率',
            'p50', 'p80', 'p95', 'p99', '平均', '最大', 'QPS',
        ]]
        for item in measured:
            latency = item['latencyMs']
            rows.append([
                item['key'],
                item['name'],
                str(item['requests']),
                str(item['failure']),
                f"{item['successRate'] * 100:.1f}%",
                format_ms(latency['p50']),
                format_ms(latency['p80']),
                format_ms(latency['p95']),
                format_ms(latency['p99']),
                format_ms(latency['avg']),
                format_ms(latency['max']),
                f"{item['qps']:.2f}",
            ])
        lines.append('')
        lines.append(
            f'功能维度指标（耗时单位 ms；成功 = HTTP 2xx 且业务码 {SUCCESS_CODE}；百分位线性插值）'
        )
        lines.append(render_table(rows, [False, False, True, True, True, True, True, True, True, True, True, True]))
    if skipped:
        lines.append('')
        lines.append('跳过的功能:')
        for item in skipped:
            lines.append(f"  - {item['key']} ({item['name']}): {item['reason']}")
    lines.append('')
    summary = report['summary']
    lines.append(
        f"总计: 功能 {summary['features']} 个，完成压测 {summary['measured']} 个，"
        f"跳过 {summary['skipped']} 个；请求 {summary['requests']} 次，失败 {summary['failures']} 次"
    )
    return '\n'.join(lines)


def build_csv(report):
    buffer = io.StringIO()
    writer = csv.writer(buffer, lineterminator='\n')
    writer.writerow([
        'key', 'name', 'group', 'status', 'requests', 'success', 'failure', 'success_rate',
        'p50_ms', 'p80_ms', 'p95_ms', 'p99_ms', 'avg_ms', 'min_ms', 'max_ms', 'qps', 'reason',
    ])
    for item in report['features']:
        if item.get('status') != 'ok':
            writer.writerow([
                item['key'], item['name'], item['group'], item['status'],
                '', '', '', '', '', '', '', '', '', '', '', '', item.get('reason') or '',
            ])
            continue
        latency = item['latencyMs']
        writer.writerow([
            item['key'], item['name'], item['group'], 'ok', item['requests'], item['success'],
            item['failure'], item['successRate'],
            latency['p50'], latency['p80'], latency['p95'], latency['p99'],
            latency['avg'], latency['min'], latency['max'], item['qps'], '',
        ])
    return buffer.getvalue()


def _report_stamp():
    return datetime.datetime.now().strftime('%Y%m%d-%H%M%S')


def write_reports(report, report_dir):
    os.makedirs(report_dir, exist_ok=True)
    base = os.path.join(report_dir, f'perf-report-{_report_stamp()}')
    json_path = base + '.json'
    csv_path = base + '.csv'
    with open(json_path, 'w', encoding='utf-8') as handle:
        json.dump(report, handle, ensure_ascii=False, indent=2)
        handle.write('\n')
    with open(csv_path, 'w', encoding='utf-8', newline='') as handle:
        handle.write(build_csv(report))
    return json_path, csv_path


def run_bench(args):
    report_dir = getattr(args, 'report_dir', None)
    if not report_dir:
        report_dir = os.path.join(
            os.path.dirname(os.path.dirname(os.path.abspath(__file__))), 'reports'
        )
    opts = {
        'base_url': (
            getattr(args, 'base_url', None) or os.environ.get('WINDY_BASE_URL') or 'http://localhost:9768'
        ).rstrip('/'),
        'user': getattr(args, 'user', None) or os.environ.get('WINDY_USER') or 'windy',
        'password': (
            getattr(args, 'password')
            if getattr(args, 'password', None) is not None
            else (os.environ.get('WINDY_PASSWORD') or 'admin')
        ),
        'concurrency': getattr(args, 'concurrency', 4),
        'iterations': getattr(args, 'iterations', 30),
        'warmup': getattr(args, 'warmup', 2),
        'timeout_ms': getattr(args, 'timeout', 30000),
        'slowest': getattr(args, 'slowest', 5),
        'report_dir': os.path.abspath(str(report_dir)),
        'no_report': bool(getattr(args, 'no_report', False)),
        'json_only': bool(getattr(args, 'json', False)),
        'fail_on_error': bool(getattr(args, 'fail_on_error', False)),
    }
    if opts['concurrency'] < 1:
        raise ValueError(f"参数 --concurrency 需要 >= 1 的数字，收到: {opts['concurrency']}")
    if opts['iterations'] < 1:
        raise ValueError('--iterations 必须大于 0')
    if opts['warmup'] < 0:
        raise ValueError('--warmup 不能小于 0')
    if opts['timeout_ms'] < 100:
        raise ValueError(f"参数 --timeout 需要 >= 100 的数字，收到: {opts['timeout_ms']}")
    if opts['slowest'] < 0:
        raise ValueError(f"参数 --slowest 需要非负整数，收到: {opts['slowest']}")

    def log(*parts):
        if not opts['json_only']:
            print(*parts)

    selected = select_features(getattr(args, 'features', 'all'))

    log(f"[bench] 登录 {opts['base_url']} 用户={opts['user']}")
    auth = login(opts)
    if auth['password_reset_required']:
        log('[bench] 提示: 账号被要求重置密码，但本次登录已返回 token，继续压测')
    log('[bench] 采集压测样本 ID...')
    ctx = discover_context(opts, auth['token'])
    log(
        f"[bench] 样本: space={ctx['space_id'] or '-'} service={ctx['service_id'] or '-'} "
        f"需求={len(ctx['demand_ids'])} 缺陷={len(ctx['bug_ids'])} 迭代={len(ctx['iteration_ids'])} "
        f"用例集={len(ctx['test_case_ids'])} 用例={len(ctx['feature_ids'])} "
        f"用例历史={len(ctx['feature_history_ids'])} 任务记录={len(ctx['task_record_ids'])} "
        f"流水线历史={len(ctx['pipeline_history_ids'])}"
    )

    results = []
    for index, feature in enumerate(selected):
        reason = feature['resolve'](ctx)
        if reason is not True:
            results.append({
                'key': feature['key'],
                'name': feature['name'],
                'group': feature['group'],
                'status': 'skipped',
                'reason': reason,
            })
            log(f"[bench] [{index + 1}/{len(selected)}] {feature['key']} 跳过：{reason}")
            continue
        log(
            f"[bench] [{index + 1}/{len(selected)}] {feature['key']} ({feature['name']}) "
            f"并发={opts['concurrency']} 请求={opts['iterations']} 预热={opts['warmup']}"
        )
        result = run_feature(feature, ctx, auth['token'], opts)
        results.append(result)
        log(
            f"          p80={format_ms(result['latencyMs']['p80'])} "
            f"p95={format_ms(result['latencyMs']['p95'])} "
            f"p99={format_ms(result['latencyMs']['p99'])} 失败={result['failure']}"
        )

    report = build_report(opts, ctx, results)
    if opts['json_only']:
        print(json.dumps(report, ensure_ascii=False, indent=2))
    else:
        print(render_console_report(report))
    if not opts['no_report']:
        json_path, csv_path = write_reports(report, opts['report_dir'])
        if not opts['json_only']:
            print(f'报告文件: {json_path}')
            print(f'CSV 文件: {csv_path}')
    return report
