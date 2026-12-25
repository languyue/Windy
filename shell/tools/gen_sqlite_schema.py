#!/usr/bin/env python3
"""把 windy.sql（MySQL mysqldump）转成 SQLite 的建表脚本与种子数据。

用法:
  python3 shell/tools/gen_sqlite_schema.py

产物:
  windy-console/windy-starter/src/main/resources/sql/sqlite/windy-sqlite-schema.sql
  windy-console/windy-starter/src/main/resources/sql/sqlite/windy-sqlite-data.sql

SQLite 默认导入数据与 MySQL 版保持一致：windy.sql 中所有含 INSERT 的表全部迁入默认种子。
脚本末尾会用临时 SQLite 库导入一遍产物做自检，任一校验失败以非 0 退出。
"""

import json
import os
import re
import sqlite3
import sys
import tempfile

ROOT = os.path.abspath(os.path.join(os.path.dirname(__file__), "..", ".."))
SOURCE = os.path.join(
    ROOT, "windy-console", "windy-starter", "src", "main", "resources", "sql", "windy.sql"
)
OUT_DIR = os.path.join(
    ROOT, "windy-console", "windy-starter", "src", "main", "resources", "sql", "sqlite"
)
SCHEMA_OUT = os.path.join(OUT_DIR, "windy-sqlite-schema.sql")
DATA_OUT = os.path.join(OUT_DIR, "windy-sqlite-data.sql")

EXPECTED_TABLES = 71
EXPECTED_INDEXES = 145

# SQLite 默认种子与 MySQL 版保持一致：windy.sql 中所有含 INSERT 的表都在此清单内，
# 包含账号/组织/角色权限、服务与 API、用例与任务、需求与空间、环境、流水线及模 版等默认数据。
# 调度日志、乐观锁、令牌等运行态表已清空，表名保留在清单中以便按需恢复导出。
# 新增带默认数据的表时必须同步加入清单，否则生成脚本会直接失败。
SEED_TABLES = [
    "api_token",
    "bug",
    "business_status",
    "comment",
    "demand",
    "dispatch_log",
    "environment",
    "environment_app",
    "environment_deploy_record",
    "execute_point",
    "execute_template",
    "feature_info",
    "iteration",
    "microservice",
    "node_bind",
    "node_record",
    "optimistic_lock",
    "password_reset_request",
    "pipeline",
    "pipeline_action",
    "pipeline_action_env",
    "pipeline_action_env_var",
    "pipeline_deployment",
    "pipeline_history",
    "pipeline_node",
    "pipeline_pr",
    "pipeline_stage",
    "pipeline_template",
    "resource",
    "resource_member",
    "role",
    "role_resource",
    "service_api",
    "space",
    "sub_dispatch_log",
    "task_info",
    "task_record",
    "test_case",
    "test_case_config",
    "user",
    "user_role",
    "windy_group",
]

TYPE_MAP = {
    "bigint": "INTEGER",
    "int": "INTEGER",
    "tinyint": "INTEGER",
    "smallint": "INTEGER",
    "mediumint": "INTEGER",
    "varchar": "TEXT",
    "char": "TEXT",
    "text": "TEXT",
    "tinytext": "TEXT",
    "mediumtext": "TEXT",
    "longtext": "TEXT",
    "blob": "BLOB",
    "mediumblob": "BLOB",
    "longblob": "BLOB",
    "double": "REAL",
    "float": "REAL",
    "decimal": "REAL",
}

MYSQL_ESCAPES = {
    "0": "\0",
    "'": "'",
    '"': '"',
    "b": "\b",
    "n": "\n",
    "r": "\r",
    "t": "\t",
    "Z": "\x1a",
    "\\": "\\",
}


def iter_statements(text):
    """按分号切语句，跳过 MySQL 注释并跟踪引号状态。"""
    buf = []
    quote = None
    i = 0
    n = len(text)
    while i < n:
        ch = text[i]
        if quote is not None:
            buf.append(ch)
            if quote != "`" and ch == "\\" and i + 1 < n:
                buf.append(text[i + 1])
                i += 2
                continue
            if ch == quote:
                quote = None
            i += 1
            continue
        if ch in ("'", '"', "`"):
            quote = ch
            buf.append(ch)
            i += 1
            continue
        if ch == "/" and text.startswith("/*", i):
            end = text.find("*/", i + 2)
            if end == -1:
                break
            i = end + 2
            buf.append(" ")
            continue
        if ch == "#":
            end = text.find("\n", i)
            i = n if end == -1 else end + 1
            continue
        if text.startswith("--", i) and (i + 2 >= n or text[i + 2].isspace()):
            end = text.find("\n", i)
            i = n if end == -1 else end + 1
            continue
        if ch == ";":
            stmt = "".join(buf).strip()
            if stmt:
                yield stmt
            buf = []
            i += 1
            continue
        buf.append(ch)
        i += 1
    tail = "".join(buf).strip()
    if tail:
        yield tail


def split_top_level(body):
    """按顶层逗号切分 CREATE TABLE 的表体。"""
    parts = []
    buf = []
    depth = 0
    quote = None
    i = 0
    n = len(body)
    while i < n:
        ch = body[i]
        if quote is not None:
            buf.append(ch)
            if quote != "`" and ch == "\\" and i + 1 < n:
                buf.append(body[i + 1])
                i += 2
                continue
            if ch == quote:
                quote = None
            i += 1
            continue
        if ch in ("'", '"', "`"):
            quote = ch
            buf.append(ch)
            i += 1
            continue
        if ch == "(":
            depth += 1
            buf.append(ch)
            i += 1
            continue
        if ch == ")":
            depth -= 1
            buf.append(ch)
            i += 1
            continue
        if ch == "," and depth == 0:
            parts.append("".join(buf).strip())
            buf = []
            i += 1
            continue
        buf.append(ch)
        i += 1
    if buf:
        parts.append("".join(buf).strip())
    return [p for p in parts if p]


def skip_string(text, start):
    """start 指向单引号，返回字符串结束后的下标。"""
    i = start + 1
    n = len(text)
    while i < n:
        ch = text[i]
        if ch == "\\" and i + 1 < n:
            i += 2
            continue
        if ch == "'":
            if i + 1 < n and text[i + 1] == "'":
                i += 2
                continue
            return i + 1
        i += 1
    raise ValueError("unterminated string literal: " + text[start:start + 60])


def strip_comment_clause(text):
    """删除列定义里的 COMMENT '...' 子句。"""
    out = []
    i = 0
    n = len(text)
    while i < n:
        ch = text[i]
        if ch.isalpha():
            j = i
            while j < n and (text[j].isalnum() or text[j] == "_"):
                j += 1
            word = text[i:j].upper()
            if word == "COMMENT":
                k = j
                while k < n and text[k].isspace():
                    k += 1
                if k < n and text[k] == "'":
                    i = skip_string(text, k)
                    continue
            out.append(text[i:j])
            i = j
            continue
        out.append(ch)
        i += 1
    return "".join(out)


def normalize_spaces(text):
    return re.sub(r"[ \t\r\n]+", " ", text).strip()


def convert_column(part):
    match = re.match(r"`([^`]+)`\s+([A-Za-z]+)\s*(?:\(([\d,\s]+)\))?(.*)$", part, re.S)
    if not match:
        raise ValueError("cannot parse column definition: " + part[:80])
    name, raw_type, _size, rest = match.group(1), match.group(2).lower(), match.group(3), match.group(4)
    if raw_type not in TYPE_MAP:
        raise ValueError("unsupported column type %s in column %s" % (raw_type, name))
    rest = strip_comment_clause(rest)
    rest = re.sub(r"\bAUTO_INCREMENT\b", "", rest, flags=re.I)
    rest = re.sub(r"\bUNSIGNED\b", "", rest, flags=re.I)
    rest = re.sub(r"\bZEROFILL\b", "", rest, flags=re.I)
    rest = normalize_spaces(rest)
    sql = "`%s` %s" % (name, TYPE_MAP[raw_type])
    if rest:
        sql += " " + rest
    return sql


def strip_backticks(text):
    return text.replace("`", "")


def convert_create_table(stmt):
    match = re.match(r"CREATE TABLE\s+`([^`]+)`\s*\((.*)\)\s*ENGINE=\w+.*$", stmt, re.S | re.I)
    if not match:
        raise ValueError("cannot parse CREATE TABLE: " + stmt[:120])
    table = match.group(1)
    body = match.group(2)

    columns = []
    column_names = []
    indexes = []
    for part in split_top_level(body):
        upper = part.upper()
        if upper.startswith("PRIMARY KEY"):
            columns.append("PRIMARY KEY %s" % strip_backticks(part[len("PRIMARY KEY"):].strip()))
        elif upper.startswith("UNIQUE KEY"):
            inner = re.match(r"UNIQUE KEY\s+`([^`]+)`\s*\((.*)\)", part, re.I | re.S)
            if not inner:
                raise ValueError("cannot parse UNIQUE KEY in table %s: %s" % (table, part))
            indexes.append(build_index(table, inner.group(1), inner.group(2), unique=True))
        elif re.match(r"KEY\s+`", part, re.I):
            inner = re.match(r"KEY\s+`([^`]+)`\s*\((.*)\)", part, re.I | re.S)
            if not inner:
                raise ValueError("cannot parse KEY in table %s: %s" % (table, part))
            indexes.append(build_index(table, inner.group(1), inner.group(2), unique=False))
        elif upper.startswith("CONSTRAINT") or upper.startswith("FOREIGN KEY"):
            raise ValueError("foreign key is not supported by this converter: " + part)
        else:
            column_sql = convert_column(part)
            columns.append(column_sql)
            column_names.append(re.match(r"`([^`]+)`", column_sql).group(1))

    create_sql = "CREATE TABLE IF NOT EXISTS `%s` (\n  %s\n);" % (table, ",\n  ".join(columns))
    return table, create_sql, indexes, column_names


def build_index(table, name, raw_columns, unique):
    columns = re.sub(r"\(\s*\d+\s*\)", "", strip_backticks(raw_columns))
    columns = normalize_spaces(columns)
    prefix = "CREATE UNIQUE INDEX" if unique else "CREATE INDEX"
    # SQLite 的索引名是全库唯一，MySQL 的索引名只在表内唯一，统一加表名前缀避免冲突
    return "%s IF NOT EXISTS `%s_%s` ON `%s` (%s);" % (prefix, table, name, table, columns)


def decode_mysql_char(escape_char):
    if escape_char in MYSQL_ESCAPES:
        return MYSQL_ESCAPES[escape_char]
    if escape_char in ("%", "_"):
        # MySQL 保留反斜杠用于 LIKE 通配符
        return "\\" + escape_char
    return escape_char


def convert_value_literals(values_text):
    """把 MySQL 值列表里的字符串字面量改写成 SQLite 形式。"""
    out = []
    i = 0
    n = len(values_text)
    while i < n:
        ch = values_text[i]
        if ch != "'":
            out.append(ch)
            i += 1
            continue
        i += 1
        chars = []
        while i < n:
            c = values_text[i]
            if c == "\\" and i + 1 < n:
                chars.append(decode_mysql_char(values_text[i + 1]))
                i += 2
                continue
            if c == "'":
                if i + 1 < n and values_text[i + 1] == "'":
                    chars.append("'")
                    i += 2
                    continue
                i += 1
                break
            chars.append(c)
            i += 1
        else:
            raise ValueError("unterminated string in VALUES: " + values_text[:80])
        out.append("'" + "".join(chars).replace("'", "''") + "'")
    return "".join(out)


def convert_insert(stmt, table_columns=None):
    match = re.match(r"INSERT INTO\s+`([^`]+)`\s+VALUES\s*(.*)$", stmt, re.S | re.I)
    if not match:
        raise ValueError("cannot parse INSERT: " + stmt[:120])
    table = match.group(1)
    column_names = (table_columns or {}).get(table)
    values = convert_value_literals(match.group(2)).strip()
    if values.endswith(";"):
        values = values[:-1].strip()
    if column_names:
        # 显式列名：已迁移的老库用 ALTER TABLE 追加列后物理顺序与建表脚本不同，
        # 不写列名会把值错位到错误列上
        quoted = ", ".join("`%s`" % name for name in column_names)
        return table, "INSERT OR IGNORE INTO `%s` (%s) VALUES\n%s;" % (table, quoted, values)
    return table, "INSERT OR IGNORE INTO `%s` VALUES\n%s;" % (table, values)


def load_source():
    with open(SOURCE, "r", encoding="utf-8") as handle:
        return handle.read()


def self_check(schema_sql, data_sql):
    workdir = tempfile.mkdtemp(prefix="windy-sqlite-")
    db_path = os.path.join(workdir, "check.db")
    connection = sqlite3.connect(db_path)
    try:
        connection.executescript(schema_sql)
        connection.executescript(data_sql)

        tables = connection.execute(
            "SELECT name FROM sqlite_master WHERE type='table' AND name NOT LIKE 'sqlite_%' ORDER BY name"
        ).fetchall()
        indexes = connection.execute(
            "SELECT name FROM sqlite_master WHERE type='index' AND name NOT LIKE 'sqlite_%'"
        ).fetchall()
        if len(tables) != EXPECTED_TABLES:
            raise AssertionError("table count %d != %d" % (len(tables), EXPECTED_TABLES))
        if len(indexes) != EXPECTED_INDEXES:
            raise AssertionError("index count %d != %d" % (len(indexes), EXPECTED_INDEXES))

        user = connection.execute(
            "SELECT user_name, password, password_reset_required FROM `user` WHERE user_name='windy'"
        ).fetchone()
        if not user or not str(user[1]).startswith("$2a$"):
            raise AssertionError("default account windy password must be bcrypt hashed")
        if user[2] != 1:
            raise AssertionError("default account windy should require password reset")

        expected_rows = {
            "api_token": 2,
            "bug": 0,
            "business_status": 34,
            "comment": 0,
            "demand": 0,
            "dispatch_log": 0,
            "environment": 1,
            "environment_app": 1,
            "environment_deploy_record": 3,
            "execute_point": 2,
            "execute_template": 15,
            "feature_info": 2,
            "iteration": 1,
            "microservice": 1,
            "node_bind": 8,
            "node_record": 16,
            "optimistic_lock": 0,
            "password_reset_request": 0,
            "pipeline": 7,
            "pipeline_action": 10,
            "pipeline_action_env": 1,
            "pipeline_action_env_var": 2,
            "pipeline_deployment": 4,
            "pipeline_history": 6,
            "pipeline_node": 19,
            "pipeline_pr": 1,
            "pipeline_stage": 23,
            "pipeline_template": 4,
            "resource": 41,
            "resource_member": 3,
            "role": 10,
            "role_resource": 155,
            "service_api": 2,
            "space": 3,
            "sub_dispatch_log": 0,
            "task_info": 1,
            "task_record": 3,
            "test_case": 1,
            "test_case_config": 2,
            "user": 1,
            "user_role": 2,
            "windy_group": 1,
        }
        for table, expected in expected_rows.items():
            actual = connection.execute("SELECT count(*) FROM `%s`" % table).fetchone()[0]
            if actual != expected:
                raise AssertionError("row count of %s is %d, expected %d" % (table, actual, expected))

        check_dangling_references(connection)

        blob_type = connection.execute(
            "SELECT type FROM pragma_table_info('plugin_info') WHERE name='file_data'"
        ).fetchone()
        if not blob_type or blob_type[0].upper() != "BLOB":
            raise AssertionError("plugin_info.file_data is not BLOB")

        print("self check passed: tables=%d indexes=%d seedRows=%d"
              % (len(tables), len(indexes), sum(expected_rows.values())))
    finally:
        connection.close()
        for name in os.listdir(workdir):
            os.remove(os.path.join(workdir, name))
        os.rmdir(workdir)


def check_dangling_references(connection):
    """种子数据内部不能有悬空引用，演示数据应开箱可用。"""
    dangling_checks = {
        "resource_member.resource_id": "SELECT count(*) FROM `resource_member` "
            "WHERE `member_type`='service' AND NOT EXISTS (SELECT 1 FROM `microservice` "
            "WHERE `microservice`.`service_id`=`resource_member`.`resource_id`)",
        "execute_point.feature_id": "SELECT count(*) FROM `execute_point` WHERE NOT EXISTS "
            "(SELECT 1 FROM `feature_info` "
            "WHERE `feature_info`.`feature_id`=`execute_point`.`feature_id`)",
        "feature_info.test_case_id": "SELECT count(*) FROM `feature_info` WHERE NOT EXISTS "
            "(SELECT 1 FROM `test_case` "
            "WHERE `test_case`.`test_case_id`=`feature_info`.`test_case_id`)",
        "task_info.test_case_id": "SELECT count(*) FROM `task_info` WHERE `test_case_id` IS NOT NULL "
            "AND NOT EXISTS (SELECT 1 FROM `test_case` "
            "WHERE `test_case`.`test_case_id`=`task_info`.`test_case_id`)",
        "task_info.service_id": "SELECT count(*) FROM `task_info` WHERE `service_id` IS NOT NULL "
            "AND NOT EXISTS (SELECT 1 FROM `microservice` "
            "WHERE `microservice`.`service_id`=`task_info`.`service_id`)",
        "demand.space_id": "SELECT count(*) FROM `demand` WHERE `space_id` IS NOT NULL AND NOT EXISTS "
            "(SELECT 1 FROM `space` WHERE `space`.`space_id`=`demand`.`space_id`)",
        "node_bind.user_id": "SELECT count(*) FROM `node_bind` WHERE NOT EXISTS ("
            "SELECT 1 FROM `user` WHERE `user`.`user_id`=`node_bind`.`user_id`)",
        "pipeline.service_id": "SELECT count(*) FROM `pipeline` WHERE `service_id` <> '' "
            "AND NOT EXISTS (SELECT 1 FROM `microservice` "
            "WHERE `microservice`.`service_id`=`pipeline`.`service_id`)",
        "user_role.user_id": "SELECT count(*) FROM `user_role` WHERE NOT EXISTS ("
            "SELECT 1 FROM `user` WHERE `user`.`user_id`=`user_role`.`user_id`) "
            "AND NOT EXISTS (SELECT 1 FROM `windy_group` "
            "WHERE `windy_group`.`group_id`=`user_role`.`user_id`)",
        "resource_member.relation_id": "SELECT count(*) FROM `resource_member` WHERE NOT EXISTS "
            "(SELECT 1 FROM `user` WHERE `user`.`user_id`=`resource_member`.`relation_id`)",
        "space.user_id": "SELECT count(*) FROM `space` WHERE NOT EXISTS "
            "(SELECT 1 FROM `user` WHERE `user`.`user_id`=`space`.`user_id`)",
        "comment.user_id": "SELECT count(*) FROM `comment` WHERE `user_id` IS NOT NULL "
            "AND `user_id` <> '' AND NOT EXISTS (SELECT 1 FROM `user` "
            "WHERE `user`.`user_id`=`comment`.`user_id`)",
        "bug.proposer": "SELECT count(*) FROM `bug` WHERE `proposer` <> '' "
            "AND NOT EXISTS (SELECT 1 FROM `user` WHERE `user`.`user_id`=`bug`.`proposer`)",
        "bug.acceptor": "SELECT count(*) FROM `bug` WHERE `acceptor` <> '' "
            "AND NOT EXISTS (SELECT 1 FROM `user` WHERE `user`.`user_id`=`bug`.`acceptor`)",
        "demand.proposer": "SELECT count(*) FROM `demand` WHERE `proposer` <> '' "
            "AND NOT EXISTS (SELECT 1 FROM `user` WHERE `user`.`user_id`=`demand`.`proposer`)",
        "demand.acceptor": "SELECT count(*) FROM `demand` WHERE `acceptor` <> '' "
            "AND NOT EXISTS (SELECT 1 FROM `user` WHERE `user`.`user_id`=`demand`.`acceptor`)",
        "api_token.user_id": "SELECT count(*) FROM `api_token` WHERE NOT EXISTS "
            "(SELECT 1 FROM `user` WHERE `user`.`user_id`=`api_token`.`user_id`)",
        "password_reset_request.user_id": "SELECT count(*) FROM `password_reset_request` "
            "WHERE NOT EXISTS (SELECT 1 FROM `user` "
            "WHERE `user`.`user_id`=`password_reset_request`.`user_id`)",
    }
    for name, sql in dangling_checks.items():
        if connection.execute(sql).fetchone()[0] != 0:
            raise AssertionError("dangling reference in %s" % name)

    for node_name, config_text in connection.execute(
            "SELECT `node_name`, `config` FROM `pipeline_node`"):
        config = json.loads(config_text or "{}")
        action_id = config.get("actionId")
        if action_id and connection.execute(
                "SELECT count(*) FROM `pipeline_action` WHERE `action_id`=?",
                (action_id,)).fetchone()[0] == 0:
            raise AssertionError("pipeline_node %s references missing action %s" % (node_name, action_id))
        param_list = config.get("paramList") or {}
        refs = (("envId", "environment", "env_id"),
                ("taskId", "task_info", "task_id"))
        for key, table, column in refs:
            value = param_list.get(key)
            if value and connection.execute(
                    "SELECT count(*) FROM `%s` WHERE `%s`=?" % (table, column), (value,)).fetchone()[0] == 0:
                raise AssertionError("pipeline_node %s references missing %s=%s"
                                     % (node_name, key, value))

    if connection.execute(
            "SELECT count(*) FROM `pipeline` WHERE `stage` IS NULL OR `stage`=''").fetchone()[0]:
        raise AssertionError("pipeline stage missing")

    pr_template = connection.execute(
        "SELECT `stage_list` FROM `pipeline_template` WHERE `stage`='pr'").fetchall()
    if not pr_template:
        raise AssertionError("pr pipeline template missing")
    for (stage_list,) in pr_template:
        action_ids = [node.get("configDetail", {}).get("actionId")
                      for stage in json.loads(stage_list)
                      for node in stage.get("nodes") or []]
        if "a1b2c3d4e5f64789a0b1c2d3e4f5b601" not in action_ids \
                or "a1b2c3d4e5f64789a0b1c2d3e4f5b602" not in action_ids:
            raise AssertionError("pr pipeline template must contain PR_REVIEW and PR_MERGE nodes")
    for stage in ("staging", "prod"):
        rows = connection.execute(
            "SELECT `stage_list` FROM `pipeline_template` WHERE `stage`=?", (stage,)).fetchall()
        if not rows:
            raise AssertionError("%s pipeline template missing" % stage)
        for (stage_list,) in rows:
            for item in json.loads(stage_list):
                for node in item.get("nodes") or []:
                    action_id = node.get("configDetail", {}).get("actionId")
                    if action_id in ("62a0f23ab666417e9a7116d4e78a70a4",
                                     "5f8e2a1c9d3b4e6f8a1c3e5d7b9f2a4c"):
                        raise AssertionError("%s pipeline template must not contain build node" % stage)

    env = connection.execute(
        "SELECT count(*) FROM `environment` WHERE `env_type`=1 AND `env_status`=2").fetchone()
    if env[0] == 0:
        raise AssertionError("SSH environment missing or invalid")

    if connection.execute(
            "SELECT count(*) FROM `microservice` WHERE `config` LIKE '%github_pat%'").fetchone()[0]:
        raise AssertionError("microservice config must not contain hardcoded access token")
    if connection.execute(
            "SELECT count(*) FROM `pipeline_node` WHERE `config` LIKE '%localhost:8888%'").fetchone()[0]:
        raise AssertionError("pipeline_node config still references localhost:8888")
    if connection.execute(
            "SELECT count(*) FROM `test_case_config` WHERE `param_value` LIKE '%localhost:8888%'").fetchone()[0]:
        raise AssertionError("test_case_config still references localhost:8888")
    if connection.execute(
            "SELECT count(*) FROM `task_info` WHERE `task_config` LIKE '%localhost:8888%'").fetchone()[0]:
        raise AssertionError("task_info still references localhost:8888")


def main():
    allowed = set(SEED_TABLES)

    schema_lines = [
        "-- 由 shell/tools/gen_sqlite_schema.py 从 sql/windy.sql 生成，请勿手工修改",
        "-- 表名/列名保持与 MySQL 版本一致，索引名统一加表名前缀（SQLite 索引名全库唯一）",
        "",
    ]
    index_lines = []
    data_lines = [
        "-- 由 shell/tools/gen_sqlite_schema.py 从 sql/windy.sql 生成，请勿手工修改",
        "-- 与 MySQL 版 windy.sql 默认导入数据保持一致，重复执行安全（INSERT OR IGNORE）",
        "",
    ]
    tables = []
    table_columns = {}
    seed_tables = []

    for stmt in iter_statements(load_source()):
        upper = stmt.lstrip().upper()
        if upper.startswith("CREATE TABLE"):
            table, create_sql, indexes, column_names = convert_create_table(stmt)
            tables.append(table)
            table_columns[table] = column_names
            schema_lines.append(create_sql)
            schema_lines.append("")
            index_lines.extend(indexes)
        elif upper.startswith("INSERT INTO"):
            table, insert_sql = convert_insert(stmt, table_columns)
            if table not in allowed:
                raise AssertionError(
                    "table %s has default data in windy.sql but is not listed in SEED_TABLES" % table)
            if table not in seed_tables:
                seed_tables.append(table)
            data_lines.append(insert_sql)
        elif upper.startswith("DROP TABLE") or upper.startswith("LOCK TABLES") \
                or upper.startswith("UNLOCK TABLES") or upper.startswith("ALTER TABLE"):
            continue

    if len(tables) != EXPECTED_TABLES:
        raise AssertionError("schema table count %d != %d" % (len(tables), EXPECTED_TABLES))
    if len(index_lines) != EXPECTED_INDEXES:
        raise AssertionError("schema index count %d != %d" % (len(index_lines), EXPECTED_INDEXES))

    schema_sql = "\n".join(schema_lines + [""] + index_lines) + "\n"
    data_sql = "\n".join(data_lines) + "\n"

    self_check(schema_sql, data_sql)

    os.makedirs(OUT_DIR, exist_ok=True)
    with open(SCHEMA_OUT, "w", encoding="utf-8") as handle:
        handle.write(schema_sql)
    with open(DATA_OUT, "w", encoding="utf-8") as handle:
        handle.write(data_sql)

    print("created tables: %s" % ", ".join(tables))
    print("seed tables (rows kept): %s" % ", ".join(seed_tables))
    print("written: %s" % SCHEMA_OUT)
    print("written: %s" % DATA_OUT)


if __name__ == "__main__":
    main()
