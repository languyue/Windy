#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""Windy 数据量压测工具入口。

用法:
  python3 scripts/perf/cli.py seed  [选项]   按指定数量向数据库批量生成测试数据
  python3 scripts/perf/cli.py bench [选项]   对功能维度接口压测并统计 p80 / p95 / p99
"""

import argparse
import os
import sys

SCRIPT_DIR = os.path.dirname(os.path.abspath(__file__))
if SCRIPT_DIR not in sys.path:
    sys.path.insert(0, SCRIPT_DIR)

from lib.seed import run_seed  # noqa: E402
from lib.bench import run_bench, list_features  # noqa: E402

EPILOG = """常用示例:
  # 以 10 万条需求为基准派生各表数量（仅预览计划，不写库）
  python3 scripts/perf/cli.py seed --count 100000 --dry-run

  # 生成 10 万需求 + 派生数据，先清理旧的 perf- 数据（MySQL）
  python3 scripts/perf/cli.py seed --count 100000 --reset \\
    --db mysql://root:123456@127.0.0.1:3306/windy

  # 写入完成后刷新统计信息（SQLite 本地库默认路径 ~/.windy/windy.db）
  python3 scripts/perf/cli.py seed --count 5000 --reset --analyze --sqlite

  # 查看可压测的功能维度
  python3 scripts/perf/cli.py bench --list

  # 对全部功能维度压测（默认 http://localhost:9768，账号 windy/admin）
  python3 scripts/perf/cli.py bench --concurrency 4 --iterations 30

  # 只压测需求与流水线相关功能，输出纯 JSON
  python3 scripts/perf/cli.py bench --features demand.list,pipeline.histories --json

子命令详细帮助:
  python3 scripts/perf/cli.py seed --help
  python3 scripts/perf/cli.py bench --help
"""

SEED_EPILOG = """说明:
  - 所有生成数据的主键均以 perf- 开头，可安全识别和清理（不会删除业务数据）
  - 重复生成前必须加 --reset，否则会因检测到已有 perf- 数据而中止
  - 数据时间跨度超过 7 天时，请调大 Windy 清理任务阈值或停掉 master 清理任务
  - MySQL 模式需要 pymysql: python3 -m pip install pymysql
  - SQLite 模式使用标准库，可用 --sqlite 指定库文件（默认 ~/.windy/windy.db）
"""

BENCH_EPILOG = """指标口径:
  - 耗时：单次 HTTP 请求端到端耗时（毫秒，含读取响应体）
  - 分位：p50 / p80 / p95 / p99 使用线性插值（PERCENTILE.INC）
  - 成功：HTTP 2xx 且业务码为 Common.000000
  - 每个功能先串行预热，再以 --concurrency 并发执行 --iterations 次请求
  - 样本 ID 通过接口自动发现；某类数据为空时对应功能会标记为 skipped 并注明原因
  - 报告默认保存为 JSON + CSV 到 scripts/perf/reports/
"""


def add_db_args(parser):
    group = parser.add_argument_group('数据库连接（优先级：--db > --sqlite > 分项参数/环境变量 > 默认值）')
    group.add_argument(
        '--db',
        help='连接串：mysql://user:password@host:3306/windy 或 sqlite:///path/to/windy.db',
    )
    group.add_argument(
        '--sqlite',
        nargs='?',
        const='~/.windy/windy.db',
        default=None,
        metavar='PATH',
        help='使用 SQLite 文件库；省略 PATH 时默认 ~/.windy/windy.db',
    )
    group.add_argument('--db-host', default=None, help='MySQL 主机，默认 127.0.0.1（或 WINDY_DB_HOST）')
    group.add_argument('--db-port', default=None, help='MySQL 端口，默认 3306（或 WINDY_DB_PORT）')
    group.add_argument('--db-user', default=None, help='MySQL 用户，默认 root（或 WINDY_DB_USER）')
    group.add_argument('--db-password', default=None, help='MySQL 密码，默认空（或 WINDY_DB_PASSWORD）')
    group.add_argument('--db-name', default=None, help='MySQL 库名，默认 windy（或 WINDY_DB_NAME）')


def build_parser():
    parser = argparse.ArgumentParser(
        prog='python3 scripts/perf/cli.py',
        description='Windy 数据量压测工具',
        epilog=EPILOG,
        formatter_class=argparse.RawDescriptionHelpFormatter,
    )
    subparsers = parser.add_subparsers(dest='command', title='子命令', metavar='{seed,bench}')

    seed = subparsers.add_parser(
        'seed',
        help='按指定数量向数据库批量生成测试数据',
        description='seed 子命令：按指定数量向数据库批量生成 Windy 测试数据',
        epilog=SEED_EPILOG,
        formatter_class=argparse.RawDescriptionHelpFormatter,
    )
    quantity = seed.add_argument_group('数量参数（以 --count 为基准自动派生各表数量，也可用单表参数单独覆盖）')
    quantity.add_argument('--count', type=int, default=None, help='基准数量，默认 10000（以需求条数为基准）')
    quantity.add_argument('--iteration', type=int, default=None, help='迭代数，默认 min(count/100, 500)')
    quantity.add_argument('--demand', type=int, default=None, help='需求数，默认 count')
    quantity.add_argument('--bug', type=int, default=None, help='缺陷数，默认 count*0.5')
    quantity.add_argument('--test-case', dest='test_case', type=int, default=None, help='用例集数，默认 min(count*0.02, 500)')
    quantity.add_argument('--feature', type=int, default=None, help='用例数，默认 count*0.5')
    quantity.add_argument('--feature-history', dest='feature_history', type=int, default=None, help='用例执行历史数，默认 count*2')
    quantity.add_argument('--execute-record', dest='execute_record', type=int, default=None, help='执行点记录数，默认 count*4')
    quantity.add_argument('--task-info', dest='task_info', type=int, default=None, help='任务定义数，默认 ceil(taskRecord/10)')
    quantity.add_argument('--task-record', dest='task_record', type=int, default=None, help='任务执行记录数，默认 count*0.1')
    quantity.add_argument('--pipeline-history', dest='pipeline_history', type=int, default=None, help='流水线执行历史数，默认 count*0.1')
    quantity.add_argument('--node-record', dest='node_record', type=int, default=None, help='流水线节点记录数，默认 pipelineHistory*5')
    quantity.add_argument('--dispatch-log', dest='dispatch_log', type=int, default=None, help='派发日志数，默认 pipelineHistory')
    quantity.add_argument('--sub-dispatch-log', dest='sub_dispatch_log', type=int, default=None, help='子任务日志数，默认 nodeRecord')

    writing = seed.add_argument_group('写入选项')
    writing.add_argument('--batch', type=int, default=1000, help='每批 INSERT 行数，默认 1000')
    writing.add_argument('--days', type=int, default=180, help='数据覆盖最近天数，默认 180')
    writing.add_argument('--seed', type=int, default=20260101, help='随机种子（保证可复现），默认 20260101')
    writing.add_argument('--reset', action='store_true', help='先按 perf- 前缀清理旧数据，再重新生成')
    writing.add_argument('--analyze', action='store_true', help='写入完成后执行 ANALYZE TABLE 刷新统计信息')
    writing.add_argument('--dry-run', dest='dry_run', action='store_true', help='只打印生成计划，不连接数据库')
    add_db_args(seed)

    bench = subparsers.add_parser(
        'bench',
        help='对功能维度接口压测并统计 p80 / p95 / p99',
        description='bench 子命令：对 Windy 功能维度接口压测，输出 p80 / p95 / p99 等指标',
        epilog=BENCH_EPILOG,
        formatter_class=argparse.RawDescriptionHelpFormatter,
    )
    target = bench.add_argument_group('账号与目标')
    target.add_argument('--base-url', dest='base_url', default=None, help='服务地址，默认 http://localhost:9768（或 WINDY_BASE_URL）')
    target.add_argument('--user', default=None, help='登录账号，默认 windy（或 WINDY_USER）')
    target.add_argument('--password', default=None, help='登录密码，默认 admin（或 WINDY_PASSWORD）')

    load = bench.add_argument_group('压测参数')
    load.add_argument('--concurrency', type=int, default=4, help='每个功能的并发数，默认 4')
    load.add_argument('--iterations', type=int, default=30, help='每个功能的正式请求次数，默认 30')
    load.add_argument('--warmup', type=int, default=2, help='每个功能正式压测前的预热请求数，默认 2')
    load.add_argument('--timeout', type=int, default=30000, help='单次请求超时时间（毫秒），默认 30000')

    selection = bench.add_argument_group('功能选择')
    selection.add_argument('--list', action='store_true', help='列出全部可压测的功能 key、名称与分组')
    selection.add_argument(
        '--features',
        default='all',
        help='逗号分隔的功能 key 或中文分组名，默认 all；例: demand.list,pipeline.histories 或 需求,流水线',
    )

    output = bench.add_argument_group('输出选项')
    output.add_argument('--json', action='store_true', help='仅在控制台输出 JSON 报告（不打印过程日志）')
    output.add_argument('--no-report', dest='no_report', action='store_true', help='不写入报告文件')
    output.add_argument('--report-dir', dest='report_dir', default=None, help='报告输出目录，默认 scripts/perf/reports/')
    output.add_argument('--slowest', type=int, default=5, help='每个功能记录最慢 n 条请求到 JSON 报告，默认 5')
    output.add_argument('--fail-on-error', dest='fail_on_error', action='store_true', help='存在失败请求时以退出码 1 结束（适合 CI）')

    return parser


def main(argv=None):
    parser = build_parser()
    args = parser.parse_args(argv)
    if not args.command:
        parser.print_help()
        return 0
    try:
        if args.command == 'seed':
            run_seed(args)
            return 0
        if args.command == 'bench':
            if args.list:
                list_features()
                return 0
            report = run_bench(args)
            if args.fail_on_error and report['summary']['failures'] > 0:
                return 1
            return 0
    except KeyboardInterrupt:
        print('\n[error] 已中断', file=sys.stderr)
        return 130
    except Exception as error:  # noqa: BLE001
        print(f'[error] {error}', file=sys.stderr)
        if os.environ.get('PERF_DEBUG'):
            raise
        return 1
    return 0


if __name__ == '__main__':
    sys.exit(main())
