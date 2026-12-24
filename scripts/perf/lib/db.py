#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""数据库适配层：支持 MySQL（pymysql）与 SQLite（标准库 sqlite3）。

本工具生成的 id 统一以 perf- 开头，便于清理与识别，不会删除业务数据。
"""

import os
import sqlite3
from urllib.parse import unquote, urlsplit

# 优先查库，表为空时回退到 windy.sql 中的种子 ID
FALLBACK_CONTEXT = {
    'space_id': 'b973c0dd53844fc5b241acf79d44e798',
    'user_id': 'd595a3d55b4e47978dd25cb8acb3e753',
    'user_name': 'windy',
    'service_id': 'd738e2841bc041a38cab9d3179dd0434',
    'pipeline_id': 'e9750851db224383b49a0952d8bf1245',
    'pipeline_name': '演示开发流水线',
    'pipeline_scope': 'service',
}

# 本工具生成的 id 统一以 perf- 开头，便于清理与识别
PERF_TABLES = [
    ('iteration', 'iteration_id'),
    ('demand', 'demand_id'),
    ('bug', 'bug_id'),
    ('test_case', 'test_case_id'),
    ('feature_info', 'feature_id'),
    ('task_info', 'task_id'),
    ('task_record', 'record_id'),
    ('feature_history', 'history_id'),
    ('execute_record', 'execute_record_id'),
    ('pipeline_history', 'history_id'),
    ('node_record', 'history_id'),
    ('dispatch_log', 'log_id'),
    ('sub_dispatch_log', 'log_id'),
]


class SqliteAdapter:
    dialect = 'sqlite'
    placeholder = '?'

    def __init__(self, path):
        self.path = path
        self.conn = sqlite3.connect(path, timeout=10.0)
        self.conn.row_factory = sqlite3.Row
        cur = self.conn.cursor()
        try:
            cur.execute('PRAGMA busy_timeout = 10000')
            # 造数期间跳过外键/唯一约束校验，批量写入更快（SQLite 建表脚本本身未定义外键）
            cur.execute('PRAGMA foreign_keys = OFF')
            cur.execute('PRAGMA synchronous = OFF')
        finally:
            cur.close()

    def query(self, sql, params=()):
        cur = self.conn.cursor()
        try:
            cur.execute(sql, params or ())
            return [dict(row) for row in cur.fetchall()]
        finally:
            cur.close()

    def execute(self, sql, params=()):
        cur = self.conn.cursor()
        try:
            cur.execute(sql, params or ())
            return cur.rowcount
        finally:
            cur.close()

    def executemany(self, sql, rows):
        cur = self.conn.cursor()
        try:
            cur.executemany(sql, rows)
        finally:
            cur.close()

    def commit(self):
        self.conn.commit()

    def rollback(self):
        self.conn.rollback()

    def close(self):
        try:
            self.conn.close()
        except Exception:
            pass


class MysqlAdapter:
    dialect = 'mysql'
    placeholder = '%s'

    def __init__(self, cfg):
        try:
            import pymysql
        except ImportError as error:
            raise RuntimeError(
                'MySQL 模式需要 pymysql，请先执行: python3 -m pip install pymysql '
                '（或使用 --sqlite 指定 SQLite 库文件）'
            ) from error
        self.pymysql = pymysql
        self.conn = pymysql.connect(
            host=cfg['host'],
            port=int(cfg['port']),
            user=cfg['user'],
            password=cfg['password'],
            database=cfg['database'],
            charset='utf8mb4',
            autocommit=False,
            connect_timeout=10,
            cursorclass=pymysql.cursors.DictCursor,
        )
        # 批量造数期间跳过唯一/外键校验，减少写入开销（B+ 树仍会维护，不影响后续查询）
        try:
            cur = self.conn.cursor()
            cur.execute('SET SESSION unique_checks = 0')
            cur.execute('SET SESSION foreign_key_checks = 0')
            cur.close()
        except Exception:
            pass

    def query(self, sql, params=()):
        cur = self.conn.cursor()
        try:
            cur.execute(sql, params or ())
            return list(cur.fetchall())
        finally:
            cur.close()

    def execute(self, sql, params=()):
        cur = self.conn.cursor()
        try:
            cur.execute(sql, params or ())
            return cur.rowcount
        finally:
            cur.close()

    def executemany(self, sql, rows):
        cur = self.conn.cursor()
        try:
            # pymysql 会把单行 VALUES (%s,...) 的 executemany 合并成多值 INSERT
            cur.executemany(sql, rows)
        finally:
            cur.close()

    def commit(self):
        self.conn.commit()

    def rollback(self):
        self.conn.rollback()

    def close(self):
        try:
            self.conn.close()
        except Exception:
            pass


def parse_mysql_url(url):
    parsed = urlsplit(url)
    if parsed.scheme != 'mysql':
        raise ValueError('--db 仅支持 mysql://user:password@host:3306/database 或 sqlite:///path/to/windy.db')
    if not parsed.hostname:
        raise ValueError(f'无法解析 --db 连接串: {url}')
    return {
        'dialect': 'mysql',
        'host': parsed.hostname,
        'port': parsed.port or 3306,
        'user': unquote(parsed.username or 'root'),
        'password': unquote(parsed.password or ''),
        'database': unquote((parsed.path or '').lstrip('/')) or 'windy',
    }


def resolve_db_config(args):
    db_url = getattr(args, 'db', None)
    if db_url:
        if db_url.startswith('mysql://'):
            return parse_mysql_url(db_url)
        if db_url.startswith('sqlite://'):
            path = db_url[len('sqlite://'):]
            if not path:
                raise ValueError('--db sqlite 路径不能为空，例如 sqlite:///Users/me/.windy/windy.db')
            return {'dialect': 'sqlite', 'path': os.path.abspath(os.path.expanduser(path))}
        raise ValueError('--db 仅支持 mysql://user:password@host:3306/database 或 sqlite:///path/to/windy.db')

    sqlite_arg = getattr(args, 'sqlite', None)
    if sqlite_arg is not None:
        path = sqlite_arg if isinstance(sqlite_arg, str) and sqlite_arg else '~/.windy/windy.db'
        return {'dialect': 'sqlite', 'path': os.path.abspath(os.path.expanduser(path))}

    return {
        'dialect': 'mysql',
        'host': getattr(args, 'db_host', None) or os.environ.get('WINDY_DB_HOST') or '127.0.0.1',
        'port': int(getattr(args, 'db_port', None) or os.environ.get('WINDY_DB_PORT') or 3306),
        'user': getattr(args, 'db_user', None) or os.environ.get('WINDY_DB_USER') or 'root',
        'password': (
            getattr(args, 'db_password', None)
            if getattr(args, 'db_password', None) is not None
            else os.environ.get('WINDY_DB_PASSWORD', '')
        ),
        'database': getattr(args, 'db_name', None) or os.environ.get('WINDY_DB_NAME') or 'windy',
    }


def describe_db_config(cfg):
    if cfg['dialect'] == 'sqlite':
        return 'sqlite://' + cfg['path']
    return f"mysql://{cfg['user']}@{cfg['host']}:{cfg['port']}/{cfg['database']}"


def connect(cfg):
    if cfg['dialect'] == 'sqlite':
        path = cfg['path']
        if not os.path.exists(path):
            raise RuntimeError(
                f'SQLite 数据库文件不存在: {path}\n'
                '请先启动一次 Windy（未配置 DB_HOST 时会自动初始化 ~/.windy/windy.db），'
                '或用 --sqlite <path> 指定正确的库文件'
            )
        try:
            return SqliteAdapter(path)
        except sqlite3.Error as error:
            raise RuntimeError(f'打开 SQLite 失败（{path}）：{error}') from error
    try:
        return MysqlAdapter(cfg)
    except RuntimeError:
        raise
    except Exception as error:
        raise RuntimeError(f'连接 MySQL 失败（{describe_db_config(cfg)}）：{error}') from error


def first_row(conn, sql, params=()):
    rows = conn.query(sql, params)
    return rows[0] if rows else None


def insert_batches(conn, table, columns, total, build_row, batch_size, on_progress=None):
    """分批多值 INSERT：build_row(i) 返回与 columns 对齐的序列。"""
    if total <= 0:
        return
    column_sql = ', '.join('`' + c + '`' for c in columns)
    placeholders = ', '.join([conn.placeholder] * len(columns))
    sql = f'INSERT INTO `{table}` ({column_sql}) VALUES ({placeholders})'
    # 控制单个事务大小：MySQL 50k 行提交一次，SQLite 20k 行提交一次
    commit_every = 50000 if conn.dialect == 'mysql' else 20000
    pending = 0
    for start in range(0, total, batch_size):
        end = min(total, start + batch_size)
        rows = []
        for i in range(start, end):
            row = build_row(i)
            if len(row) != len(columns):
                raise ValueError(
                    f'{table} 第 {i} 行字段数({len(row)})与列定义({len(columns)})不一致'
                )
            rows.append(row)
        conn.executemany(sql, rows)
        pending += len(rows)
        if pending >= commit_every:
            conn.commit()
            pending = 0
        if on_progress:
            on_progress(end, total)
    if pending:
        conn.commit()


def load_seed_context(conn):
    """读取造数上下文：空间、用户、服务、流水线。表为空时回退到 windy.sql 种子 ID。"""
    ctx = dict(FALLBACK_CONTEXT)
    warnings = []

    def safe_first(sql, params=()):
        try:
            return first_row(conn, sql, params)
        except Exception:
            return None

    space = safe_first('SELECT space_id FROM `space` WHERE space_id IS NOT NULL ORDER BY id LIMIT 1')
    if space and space.get('space_id'):
        ctx['space_id'] = space['space_id']
    else:
        warnings.append('space 表为空，使用种子空间 ID')

    user = safe_first(
        'SELECT user_id, user_name FROM `user` WHERE user_name = %s ORDER BY id LIMIT 1'
        if conn.dialect == 'mysql'
        else 'SELECT user_id, user_name FROM `user` WHERE user_name = ? ORDER BY id LIMIT 1',
        ['windy'],
    )
    if not user:
        user = safe_first('SELECT user_id, user_name FROM `user` ORDER BY id LIMIT 1')
    if user and user.get('user_id'):
        ctx['user_id'] = user['user_id']
        ctx['user_name'] = user.get('user_name') or ctx['user_name']
    else:
        warnings.append('user 表为空，使用种子用户 ID')

    service = safe_first('SELECT service_id FROM `microservice` ORDER BY id LIMIT 1')
    if service and service.get('service_id'):
        ctx['service_id'] = service['service_id']
    else:
        warnings.append('microservice 表为空，使用种子服务 ID')

    ph = '%s' if conn.dialect == 'mysql' else '?'
    pipeline = safe_first(
        f'SELECT pipeline_id, pipeline_name, service_id, scope FROM `pipeline` '
        f'WHERE service_id = {ph} ORDER BY id LIMIT 1',
        [ctx['service_id']],
    )
    if not pipeline:
        pipeline = safe_first(
            'SELECT pipeline_id, pipeline_name, service_id, scope FROM `pipeline` ORDER BY id LIMIT 1'
        )
    if pipeline and pipeline.get('pipeline_id'):
        ctx['pipeline_id'] = pipeline['pipeline_id']
        ctx['pipeline_name'] = pipeline.get('pipeline_name') or ctx['pipeline_name']
        ctx['pipeline_scope'] = pipeline.get('scope') or 'service'
        if pipeline.get('service_id'):
            ctx['service_id'] = pipeline['service_id']
    else:
        warnings.append('pipeline 表为空，使用种子流水线 ID')

    return ctx, warnings


def count_perf_rows(conn):
    total = 0
    detail = {}
    for table, column in PERF_TABLES:
        try:
            row = first_row(
                conn, f"SELECT COUNT(*) AS c FROM `{table}` WHERE `{column}` LIKE 'perf-%'"
            )
            count = int(row['c']) if row else 0
            if count > 0:
                detail[table] = count
                total += count
        except Exception:
            # 表不存在时忽略，交由后续写入阶段报错
            pass
    return total, detail


def _delete_chunk(conn, table, column, chunk):
    if conn.dialect == 'mysql':
        return conn.execute(
            f"DELETE FROM `{table}` WHERE `{column}` LIKE 'perf-%' LIMIT {chunk}"
        )
    # SQLite 默认编译不开启 DELETE ... LIMIT，改用主键子查询
    return conn.execute(
        f"DELETE FROM `{table}` WHERE `id` IN "
        f"(SELECT `id` FROM `{table}` WHERE `{column}` LIKE 'perf-%' LIMIT {chunk})"
    )


def reset_perf_data(conn, log=None):
    """先删子表再删主表；分块删除避免单个大事务撑爆 undo log / 长时间持锁。"""
    delete_order = [
        ('sub_dispatch_log', 'log_id'),
        ('dispatch_log', 'log_id'),
        ('node_record', 'history_id'),
        ('pipeline_history', 'history_id'),
        ('execute_record', 'execute_record_id'),
        ('feature_history', 'history_id'),
        ('task_record', 'record_id'),
        ('task_info', 'task_id'),
        ('feature_info', 'feature_id'),
        ('test_case', 'test_case_id'),
        ('bug', 'bug_id'),
        ('demand', 'demand_id'),
        ('iteration', 'iteration_id'),
    ]
    chunk = 50000
    grand_total = 0
    for table, column in delete_order:
        deleted = 0
        while True:
            try:
                affected = _delete_chunk(conn, table, column, chunk)
                conn.commit()
            except Exception:
                # 表不存在（例如未完整初始化）则跳过
                try:
                    conn.rollback()
                except Exception:
                    pass
                break
            affected = int(affected or 0)
            deleted += affected
            if affected < chunk:
                break
        if deleted > 0:
            grand_total += deleted
            if log:
                log(f'  - 清理 {table}: {deleted:,} 行')
    return grand_total


def analyze_tables(conn, tables, log=None):
    for table in tables:
        try:
            if conn.dialect == 'mysql':
                conn.execute(f'ANALYZE TABLE `{table}`')
            else:
                conn.execute(f'ANALYZE `{table}`')
                conn.commit()
            if log:
                log(f'  - ANALYZE TABLE {table}')
        except Exception as error:
            if log:
                log(f'  - ANALYZE TABLE {table} 失败: {error}')
