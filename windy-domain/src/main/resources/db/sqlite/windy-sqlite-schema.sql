-- 由 shell/tools/gen_sqlite_schema.py 从 sql/windy.sql 生成，请勿手工修改
-- 表名/列名保持与 MySQL 版本一致，索引名统一加表名前缀（SQLite 索引名全库唯一）

CREATE TABLE IF NOT EXISTS `bind_branch` (
  `id` INTEGER NOT NULL,
  `bind_id` TEXT NOT NULL,
  `git_branch` TEXT NOT NULL,
  `git_url` TEXT NOT NULL,
  `pipeline_id` TEXT NOT NULL,
  `is_choose` INTEGER NOT NULL,
  `create_time` INTEGER NOT NULL,
  `update_time` INTEGER DEFAULT NULL,
  PRIMARY KEY (id)
);

CREATE TABLE IF NOT EXISTS `bug` (
  `id` INTEGER NOT NULL,
  `bug_id` TEXT NOT NULL,
  `parent_id` TEXT DEFAULT NULL,
  `bug_name` TEXT NOT NULL DEFAULT '',
  `environment` TEXT DEFAULT NULL,
  `scene` TEXT NOT NULL DEFAULT '',
  `replay_step` TEXT DEFAULT NULL,
  `expect_result` TEXT DEFAULT NULL,
  `real_result` TEXT DEFAULT NULL,
  `proposer_name` TEXT DEFAULT '',
  `proposer` TEXT NOT NULL DEFAULT '',
  `acceptor_name` TEXT DEFAULT NULL,
  `acceptor` TEXT DEFAULT NULL,
  `start_time` INTEGER DEFAULT NULL,
  `tags` TEXT DEFAULT NULL,
  `level` INTEGER NOT NULL,
  `expect_time` INTEGER DEFAULT NULL,
  `status` INTEGER NOT NULL DEFAULT '1',
  `relation_id` TEXT DEFAULT NULL,
  `create_time` INTEGER NOT NULL,
  `update_time` INTEGER DEFAULT NULL,
  `iteration_id` TEXT DEFAULT NULL,
  `space_id` TEXT NOT NULL DEFAULT '',
  `workload` INTEGER NOT NULL DEFAULT '0',
  PRIMARY KEY (id)
);

CREATE TABLE IF NOT EXISTS `build_tool` (
  `id` INTEGER NOT NULL,
  `tool_id` TEXT NOT NULL DEFAULT '',
  `name` TEXT NOT NULL DEFAULT '',
  `type` TEXT NOT NULL DEFAULT '',
  `install_path` TEXT NOT NULL DEFAULT '',
  `description` TEXT DEFAULT NULL,
  `create_time` INTEGER NOT NULL,
  `update_time` INTEGER DEFAULT NULL,
  `build_config` TEXT DEFAULT NULL,
  PRIMARY KEY (id)
);

CREATE TABLE IF NOT EXISTS `business_status` (
  `id` INTEGER NOT NULL,
  `status_name` TEXT DEFAULT NULL,
  `type` TEXT DEFAULT NULL,
  `sort` INTEGER DEFAULT NULL,
  `status_value` INTEGER DEFAULT NULL,
  `status_color` TEXT DEFAULT NULL,
  `operate_type` INTEGER DEFAULT '1',
  PRIMARY KEY (id)
);

CREATE TABLE IF NOT EXISTS `code_change` (
  `id` INTEGER NOT NULL,
  `change_id` TEXT NOT NULL,
  `change_name` TEXT DEFAULT NULL,
  `change_desc` TEXT DEFAULT NULL,
  `change_branch` TEXT NOT NULL,
  `relation_id` TEXT DEFAULT NULL,
  `service_id` TEXT NOT NULL,
  `relation_type` INTEGER DEFAULT NULL,
  `relation_name` TEXT DEFAULT NULL,
  `create_time` INTEGER NOT NULL,
  `update_time` INTEGER DEFAULT NULL,
  PRIMARY KEY (id)
);

CREATE TABLE IF NOT EXISTS `comment` (
  `id` INTEGER NOT NULL,
  `comment_id` TEXT DEFAULT NULL,
  `relative_id` TEXT DEFAULT NULL,
  `comment` TEXT DEFAULT NULL,
  `user_id` TEXT DEFAULT NULL,
  `user_name` TEXT DEFAULT NULL,
  `create_time` INTEGER NOT NULL,
  `update_time` INTEGER DEFAULT NULL,
  PRIMARY KEY (id)
);

CREATE TABLE IF NOT EXISTS `demand` (
  `id` INTEGER NOT NULL,
  `demand_id` TEXT NOT NULL,
  `parent_id` TEXT DEFAULT NULL,
  `demand_name` TEXT DEFAULT NULL,
  `demand_content` TEXT DEFAULT NULL,
  `customer_value` TEXT DEFAULT NULL,
  `proposer_name` TEXT NOT NULL DEFAULT '',
  `proposer` TEXT NOT NULL DEFAULT '',
  `acceptor_name` TEXT DEFAULT NULL,
  `acceptor` TEXT DEFAULT NULL,
  `accept_time` INTEGER DEFAULT NULL,
  `status` INTEGER NOT NULL,
  `level` INTEGER DEFAULT NULL,
  `expect_time` INTEGER NOT NULL,
  `start_time` INTEGER DEFAULT NULL,
  `workload` INTEGER DEFAULT '0',
  `tag` TEXT DEFAULT NULL,
  `create_time` INTEGER NOT NULL,
  `update_time` INTEGER DEFAULT NULL,
  `iteration_id` TEXT DEFAULT NULL,
  `space_id` TEXT DEFAULT NULL,
  PRIMARY KEY (id)
);

CREATE TABLE IF NOT EXISTS `dispatch_log` (
  `id` INTEGER NOT NULL,
  `log_id` TEXT NOT NULL,
  `log_type` INTEGER NOT NULL,
  `source_id` TEXT NOT NULL DEFAULT '',
  `source_name` TEXT DEFAULT NULL,
  `node_ip` TEXT DEFAULT NULL,
  `log_status` INTEGER NOT NULL DEFAULT '1',
  `lock_version` INTEGER DEFAULT NULL,
  `source_record_id` TEXT DEFAULT NULL,
  `create_time` INTEGER NOT NULL,
  `update_time` INTEGER NOT NULL,
  PRIMARY KEY (id)
);

CREATE TABLE IF NOT EXISTS `environment` (
  `id` INTEGER NOT NULL,
  `env_id` TEXT NOT NULL,
  `env_name` TEXT NOT NULL,
  `env_code` TEXT NOT NULL,
  `env_category` INTEGER NOT NULL DEFAULT '1',
  `env_level` INTEGER DEFAULT NULL,
  `env_type` INTEGER NOT NULL DEFAULT '2',
  `env_status` INTEGER NOT NULL DEFAULT '2',
  `health_status` INTEGER NOT NULL DEFAULT '0',
  `last_check_at` INTEGER DEFAULT NULL,
  `last_check_msg` TEXT DEFAULT NULL,
  `env_params` TEXT,
  `registry_list` TEXT,
  `baseline_env_id` TEXT DEFAULT NULL,
  `fallback_mode` INTEGER NOT NULL DEFAULT '0',
  `expire_at` INTEGER DEFAULT NULL,
  `entry_url` TEXT DEFAULT NULL,
  `remark` TEXT DEFAULT NULL,
  `owner_id` TEXT DEFAULT NULL,
  `creator_id` TEXT DEFAULT NULL,
  `create_time` INTEGER NOT NULL,
  `update_time` INTEGER DEFAULT NULL,
  PRIMARY KEY (id)
);

CREATE TABLE IF NOT EXISTS `environment_app` (
  `id` INTEGER NOT NULL,
  `env_id` TEXT NOT NULL,
  `service_id` TEXT NOT NULL,
  `service_name` TEXT DEFAULT NULL,
  `version` TEXT DEFAULT NULL,
  `deploy_status` INTEGER NOT NULL DEFAULT '0',
  `deploy_time` INTEGER DEFAULT NULL,
  `local_instance_count` INTEGER DEFAULT '0',
  `fallback_instance_count` INTEGER DEFAULT '0',
  `message` TEXT DEFAULT NULL,
  `create_time` INTEGER NOT NULL,
  `update_time` INTEGER DEFAULT NULL,
  PRIMARY KEY (id)
);

CREATE TABLE IF NOT EXISTS `environment_deploy_record` (
  `id` INTEGER NOT NULL,
  `record_id` TEXT NOT NULL,
  `env_id` TEXT NOT NULL,
  `service_id` TEXT NOT NULL,
  `service_name` TEXT DEFAULT NULL,
  `version` TEXT DEFAULT NULL,
  `port` INTEGER DEFAULT NULL,
  `status` INTEGER NOT NULL DEFAULT '0',
  `message` TEXT DEFAULT NULL,
  `deploy_time` INTEGER DEFAULT NULL,
  `create_time` INTEGER NOT NULL,
  PRIMARY KEY (id)
);

CREATE TABLE IF NOT EXISTS `environment_member` (
  `id` INTEGER NOT NULL,
  `env_id` TEXT NOT NULL,
  `user_id` TEXT NOT NULL,
  `role` TEXT NOT NULL DEFAULT 'MEMBER',
  `create_time` INTEGER NOT NULL,
  PRIMARY KEY (id)
);

CREATE TABLE IF NOT EXISTS `environment_port` (
  `id` INTEGER NOT NULL,
  `env_id` TEXT NOT NULL,
  `service_id` TEXT NOT NULL,
  `port` INTEGER NOT NULL,
  `create_time` INTEGER NOT NULL,
  `update_time` INTEGER DEFAULT NULL,
  PRIMARY KEY (id)
);

CREATE TABLE IF NOT EXISTS `environment_renew_log` (
  `id` INTEGER NOT NULL,
  `env_id` TEXT NOT NULL,
  `old_expire_at` INTEGER DEFAULT NULL,
  `new_expire_at` INTEGER DEFAULT NULL,
  `reason` TEXT NOT NULL,
  `operator_id` TEXT DEFAULT NULL,
  `operator_name` TEXT DEFAULT NULL,
  `create_time` INTEGER NOT NULL,
  PRIMARY KEY (id)
);

CREATE TABLE IF NOT EXISTS `environment_variable` (
  `id` INTEGER NOT NULL,
  `variable_id` TEXT NOT NULL,
  `env_id` TEXT NOT NULL,
  `var_key` TEXT NOT NULL,
  `var_value` TEXT,
  `is_secret` INTEGER NOT NULL DEFAULT '0',
  `description` TEXT DEFAULT NULL,
  `create_time` INTEGER NOT NULL,
  `update_time` INTEGER DEFAULT NULL,
  PRIMARY KEY (id)
);

CREATE TABLE IF NOT EXISTS `execute_point` (
  `id` INTEGER NOT NULL,
  `point_id` TEXT NOT NULL,
  `execute_type` INTEGER DEFAULT '1',
  `feature_id` TEXT NOT NULL,
  `description` TEXT DEFAULT NULL,
  `feature_info` TEXT NOT NULL,
  `compare_define` TEXT,
  `variables` TEXT DEFAULT NULL,
  `test_stage` INTEGER NOT NULL,
  `sort_order` INTEGER DEFAULT NULL,
  `template_id` TEXT DEFAULT NULL,
  `create_time` INTEGER NOT NULL,
  `update_time` INTEGER DEFAULT NULL,
  PRIMARY KEY (id)
);

CREATE TABLE IF NOT EXISTS `execute_record` (
  `id` INTEGER NOT NULL,
  `execute_record_id` TEXT NOT NULL,
  `history_id` TEXT NOT NULL,
  `status` INTEGER NOT NULL DEFAULT '1',
  `execute_result` TEXT,
  `execute_point_name` TEXT DEFAULT NULL,
  `execute_point_id` TEXT DEFAULT NULL,
  `execute_type` INTEGER DEFAULT NULL,
  `test_stage` INTEGER DEFAULT NULL,
  `create_time` INTEGER NOT NULL,
  `update_time` INTEGER DEFAULT NULL,
  PRIMARY KEY (id)
);

CREATE TABLE IF NOT EXISTS `execute_template` (
  `id` INTEGER NOT NULL,
  `template_id` TEXT NOT NULL,
  `template_type` INTEGER DEFAULT '1',
  `service` TEXT DEFAULT NULL,
  `method` TEXT DEFAULT NULL,
  `name` TEXT DEFAULT NULL,
  `owner` TEXT DEFAULT NULL,
  `description` TEXT DEFAULT NULL,
  `source` TEXT DEFAULT NULL,
  `param` TEXT,
  `invoke_type` INTEGER DEFAULT NULL,
  `header` TEXT,
  `related_id` TEXT DEFAULT NULL,
  `create_time` INTEGER NOT NULL,
  `update_time` INTEGER DEFAULT NULL,
  PRIMARY KEY (id)
);

CREATE TABLE IF NOT EXISTS `feature_history` (
  `id` INTEGER NOT NULL,
  `history_id` TEXT NOT NULL,
  `feature_id` TEXT NOT NULL DEFAULT '',
  `feature_name` TEXT DEFAULT NULL,
  `record_id` TEXT DEFAULT NULL,
  `execute_status` INTEGER DEFAULT NULL,
  `create_time` INTEGER NOT NULL,
  `update_time` INTEGER DEFAULT NULL,
  PRIMARY KEY (id)
);

CREATE TABLE IF NOT EXISTS `feature_info` (
  `id` INTEGER NOT NULL,
  `test_case_id` TEXT NOT NULL DEFAULT '',
  `feature_id` TEXT NOT NULL DEFAULT '',
  `feature_name` TEXT DEFAULT NULL,
  `parent_id` TEXT DEFAULT NULL,
  `feature_type` INTEGER NOT NULL DEFAULT '1',
  `status` INTEGER NOT NULL DEFAULT '1',
  `create_time` INTEGER NOT NULL,
  `update_time` INTEGER DEFAULT NULL,
  `sort_order` INTEGER DEFAULT '1',
  `description` TEXT DEFAULT NULL,
  PRIMARY KEY (id)
);

CREATE TABLE IF NOT EXISTS `feature_tag` (
  `feature_id` TEXT NOT NULL,
  `tag_value` TEXT NOT NULL,
  `create_time` INTEGER NOT NULL,
  PRIMARY KEY (feature_id,tag_value)
);

CREATE TABLE IF NOT EXISTS `generate_record` (
  `id` INTEGER NOT NULL,
  `record_id` TEXT NOT NULL,
  `service_id` TEXT NOT NULL DEFAULT '',
  `execute_params` TEXT DEFAULT NULL,
  `result` TEXT,
  `status` INTEGER NOT NULL DEFAULT '1',
  `version` TEXT NOT NULL,
  `description` TEXT DEFAULT NULL,
  `create_time` INTEGER NOT NULL,
  `update_time` INTEGER DEFAULT NULL,
  PRIMARY KEY (id)
);

CREATE TABLE IF NOT EXISTS `iteration` (
  `id` INTEGER NOT NULL,
  `iteration_id` TEXT NOT NULL DEFAULT '',
  `name` TEXT NOT NULL DEFAULT '',
  `description` TEXT DEFAULT NULL,
  `start_time` INTEGER NOT NULL,
  `end_time` INTEGER NOT NULL,
  `status` INTEGER NOT NULL DEFAULT '1',
  `create_time` INTEGER NOT NULL,
  `update_time` INTEGER DEFAULT NULL,
  `user_id` TEXT NOT NULL DEFAULT '',
  `space_id` TEXT NOT NULL DEFAULT '',
  PRIMARY KEY (id)
);

CREATE TABLE IF NOT EXISTS `metric_alert_rule` (
  `id` INTEGER NOT NULL,
  `rule_id` TEXT DEFAULT NULL,
  `metric_id` TEXT DEFAULT NULL,
  `trigger_condition` TEXT DEFAULT NULL,
  `notify_channel` INTEGER DEFAULT NULL,
  `notify_template` TEXT DEFAULT NULL,
  `create_time` INTEGER NOT NULL,
  `update_time` INTEGER DEFAULT NULL,
  PRIMARY KEY (id)
);

CREATE TABLE IF NOT EXISTS `metric_definition` (
  `id` INTEGER NOT NULL,
  `metric_id` TEXT NOT NULL,
  `metric_name` TEXT DEFAULT NULL,
  `category` TEXT DEFAULT NULL,
  `calc_type` TEXT DEFAULT NULL,
  `create_time` INTEGER NOT NULL,
  `update_time` INTEGER DEFAULT NULL,
  PRIMARY KEY (id)
);

CREATE TABLE IF NOT EXISTS `metric_result` (
  `id` INTEGER NOT NULL,
  `metric_id` TEXT NOT NULL,
  `metric_value` REAL DEFAULT NULL,
  `dimension` INTEGER DEFAULT NULL,
  `related_id` TEXT DEFAULT NULL,
  `tag` TEXT DEFAULT NULL,
  `result_name` TEXT DEFAULT NULL,
  `result_type` TEXT DEFAULT NULL,
  `create_time` INTEGER NOT NULL,
  PRIMARY KEY (id)
);

CREATE TABLE IF NOT EXISTS `metric_source_data` (
  `id` INTEGER NOT NULL,
  `source_system` TEXT DEFAULT NULL,
  `data_type` TEXT DEFAULT NULL,
  `raw_json` TEXT,
  `create_time` INTEGER NOT NULL,
  PRIMARY KEY (id)
);

CREATE TABLE IF NOT EXISTS `microservice` (
  `id` INTEGER NOT NULL,
  `service_id` TEXT NOT NULL,
  `git_url` TEXT DEFAULT NULL,
  `service_name` TEXT NOT NULL,
  `description` TEXT NOT NULL,
  `priority` INTEGER DEFAULT NULL,
  `create_time` INTEGER NOT NULL,
  `update_time` INTEGER DEFAULT NULL,
  `config` TEXT,
  `api_coverage` INTEGER DEFAULT NULL,
  PRIMARY KEY (id)
);

CREATE TABLE IF NOT EXISTS `node_bind` (
  `id` INTEGER NOT NULL,
  `node_id` TEXT NOT NULL,
  `node_name` TEXT NOT NULL,
  `user_id` TEXT DEFAULT NULL,
  `description` TEXT DEFAULT NULL,
  `create_time` INTEGER NOT NULL,
  `update_time` INTEGER DEFAULT NULL,
  PRIMARY KEY (id)
);

CREATE TABLE IF NOT EXISTS `node_config` (
  `id` INTEGER NOT NULL,
  `config_id` TEXT NOT NULL,
  `config_name` TEXT NOT NULL,
  `type` INTEGER DEFAULT NULL,
  `config_detail` TEXT,
  `sort_order` INTEGER DEFAULT NULL,
  `create_time` INTEGER NOT NULL,
  `update_time` INTEGER DEFAULT NULL,
  PRIMARY KEY (id)
);

CREATE TABLE IF NOT EXISTS `node_record` (
  `id` INTEGER NOT NULL,
  `node_id` TEXT NOT NULL,
  `record_id` TEXT NOT NULL,
  `history_id` TEXT NOT NULL,
  `code` INTEGER DEFAULT NULL,
  `record_result` TEXT,
  `context` TEXT DEFAULT NULL,
  `status` INTEGER NOT NULL DEFAULT '1',
  `create_time` INTEGER NOT NULL,
  `update_time` INTEGER DEFAULT NULL,
  PRIMARY KEY (id)
);

CREATE TABLE IF NOT EXISTS `optimistic_lock` (
  `id` INTEGER NOT NULL,
  `biz_code` TEXT NOT NULL,
  `node_name` TEXT DEFAULT NULL,
  `ip` TEXT DEFAULT NULL,
  `start_time` INTEGER DEFAULT NULL,
  `end_time` INTEGER DEFAULT NULL,
  `version` INTEGER DEFAULT NULL,
  PRIMARY KEY (id)
);

CREATE TABLE IF NOT EXISTS `pipeline` (
  `id` INTEGER NOT NULL,
  `pipeline_id` TEXT NOT NULL DEFAULT '',
  `pipeline_name` TEXT DEFAULT NULL,
  `service_id` TEXT NOT NULL,
  `pipeline_type` INTEGER DEFAULT NULL,
  `config` TEXT DEFAULT NULL,
  `execute_type` INTEGER DEFAULT NULL,
  `pipeline_status` INTEGER DEFAULT '1',
  `template_id` TEXT DEFAULT NULL,
  `template_name` TEXT DEFAULT NULL,
  `scope` TEXT NOT NULL DEFAULT 'service',
  `stage` TEXT DEFAULT NULL,
  `create_time` INTEGER NOT NULL,
  `update_time` INTEGER DEFAULT NULL,
  PRIMARY KEY (id)
);

CREATE TABLE IF NOT EXISTS `pipeline_action` (
  `id` INTEGER NOT NULL,
  `action_id` TEXT NOT NULL,
  `action_name` TEXT NOT NULL,
  `node_id` TEXT DEFAULT NULL,
  `action_url` TEXT DEFAULT NULL,
  `param_detail` TEXT,
  `query_url` TEXT DEFAULT NULL,
  `result` TEXT,
  `description` TEXT DEFAULT NULL,
  `execute_type` TEXT NOT NULL,
  `create_time` INTEGER NOT NULL,
  `update_time` INTEGER DEFAULT NULL,
  `headers` TEXT,
  `query_expression` TEXT,
  `body_type` TEXT DEFAULT NULL,
  `method` TEXT DEFAULT NULL,
  `script` TEXT,
  `definition` TEXT,
  `definition_version` INTEGER NOT NULL DEFAULT '1',
  PRIMARY KEY (id)
);

CREATE TABLE IF NOT EXISTS `pipeline_action_env` (
  `id` INTEGER NOT NULL,
  `env_id` TEXT NOT NULL,
  `env_name` TEXT NOT NULL,
  `base_url` TEXT DEFAULT NULL,
  `status` TEXT DEFAULT 'PENDING',
  `remark` TEXT DEFAULT NULL,
  `create_time` INTEGER NOT NULL,
  `update_time` INTEGER DEFAULT NULL,
  PRIMARY KEY (id)
);

CREATE TABLE IF NOT EXISTS `pipeline_action_env_var` (
  `id` INTEGER NOT NULL,
  `variable_id` TEXT NOT NULL,
  `env_id` TEXT NOT NULL,
  `var_key` TEXT NOT NULL,
  `var_value` TEXT,
  `is_secret` INTEGER NOT NULL DEFAULT '0',
  `description` TEXT DEFAULT NULL,
  `create_time` INTEGER NOT NULL,
  `update_time` INTEGER DEFAULT NULL,
  PRIMARY KEY (id)
);

CREATE TABLE IF NOT EXISTS `pipeline_history` (
  `id` INTEGER NOT NULL,
  `history_id` TEXT NOT NULL,
  `pipeline_id` TEXT NOT NULL,
  `service_id` TEXT DEFAULT NULL,
  `scope` TEXT DEFAULT NULL,
  `stage` TEXT DEFAULT NULL,
  `pr_id` TEXT DEFAULT NULL,
  `pipeline_name` TEXT DEFAULT NULL,
  `branch` TEXT NOT NULL,
  `config` TEXT DEFAULT '',
  `pipeline_status` INTEGER NOT NULL,
  `executor` TEXT DEFAULT NULL,
  `commit_id` TEXT DEFAULT NULL,
  `commit_user` TEXT DEFAULT NULL,
  `commit_message` TEXT DEFAULT NULL,
  `artifact_id` TEXT DEFAULT NULL,
  `artifact_version` TEXT DEFAULT NULL,
  `artifact_type` TEXT DEFAULT NULL,
  `artifact_digest` TEXT DEFAULT NULL,
  `current_stage_id` TEXT DEFAULT NULL,
  `stage_snapshot` TEXT DEFAULT NULL,
  `start_time` INTEGER DEFAULT NULL,
  `end_time` INTEGER DEFAULT NULL,
  `duration` INTEGER DEFAULT NULL,
  `trigger_type` INTEGER DEFAULT NULL,
  `create_time` INTEGER NOT NULL,
  `update_time` INTEGER DEFAULT NULL,
  PRIMARY KEY (id)
);

CREATE TABLE IF NOT EXISTS `pipeline_node` (
  `id` INTEGER NOT NULL,
  `node_id` TEXT NOT NULL,
  `stage_id` TEXT NOT NULL,
  `pipeline_id` TEXT NOT NULL,
  `node_name` TEXT NOT NULL,
  `type` INTEGER DEFAULT NULL,
  `config` TEXT DEFAULT NULL,
  `create_time` INTEGER NOT NULL,
  `update_time` INTEGER NOT NULL,
  `sort_order` INTEGER DEFAULT NULL,
  `parallel` INTEGER NOT NULL DEFAULT '0',
  PRIMARY KEY (id)
);

CREATE TABLE IF NOT EXISTS `pipeline_stage` (
  `id` INTEGER NOT NULL,
  `stage_id` TEXT DEFAULT NULL,
  `pipeline_id` TEXT NOT NULL,
  `config_id` TEXT DEFAULT NULL,
  `stage_name` TEXT NOT NULL,
  `type` INTEGER DEFAULT '1',
  `create_time` INTEGER NOT NULL,
  `update_time` INTEGER NOT NULL,
  `sort_order` INTEGER DEFAULT NULL,
  PRIMARY KEY (id)
);

CREATE TABLE IF NOT EXISTS `pipeline_template` (
  `id` INTEGER NOT NULL,
  `template_id` TEXT NOT NULL,
  `template_name` TEXT NOT NULL,
  `stage` TEXT NOT NULL DEFAULT 'dev',
  `description` TEXT DEFAULT NULL,
  `stage_list` TEXT NOT NULL,
  `copy_count` INTEGER NOT NULL DEFAULT '0',
  `create_user` TEXT DEFAULT NULL,
  `create_user_name` TEXT DEFAULT NULL,
  `create_time` INTEGER DEFAULT NULL,
  `update_time` INTEGER DEFAULT NULL,
  PRIMARY KEY (id)
);

CREATE TABLE IF NOT EXISTS `pipeline_service_binding` (
  `id` INTEGER NOT NULL,
  `service_id` TEXT NOT NULL,
  `stage` TEXT NOT NULL,
  `pipeline_id` TEXT NOT NULL DEFAULT '',
  `node_params` TEXT DEFAULT NULL,
  `create_time` INTEGER DEFAULT NULL,
  `update_time` INTEGER DEFAULT NULL,
  PRIMARY KEY (id)
);

CREATE TABLE IF NOT EXISTS `plugin_info` (
  `id` INTEGER NOT NULL,
  `plugin_name` TEXT NOT NULL,
  `plugin_type` INTEGER NOT NULL DEFAULT '1',
  `file_data` BLOB NOT NULL,
  `plugin_id` TEXT NOT NULL,
  `status` INTEGER NOT NULL DEFAULT '2',
  `create_time` INTEGER NOT NULL,
  `update_time` INTEGER DEFAULT NULL,
  `hash_value` TEXT DEFAULT NULL,
  PRIMARY KEY (id)
);

CREATE TABLE IF NOT EXISTS `publish_bind` (
  `id` INTEGER NOT NULL,
  `branch` TEXT NOT NULL,
  `service_id` TEXT NOT NULL,
  `pipeline_id` TEXT NOT NULL,
  `publish_id` TEXT NOT NULL,
  `publish_line` TEXT DEFAULT '',
  `status` INTEGER NOT NULL DEFAULT '1',
  `create_time` INTEGER NOT NULL,
  `update_time` INTEGER DEFAULT NULL,
  `message` TEXT DEFAULT NULL,
  PRIMARY KEY (id)
);

CREATE TABLE IF NOT EXISTS `resource` (
  `id` INTEGER NOT NULL,
  `resource_id` TEXT NOT NULL DEFAULT '',
  `resource_name` TEXT NOT NULL,
  `parent_id` TEXT DEFAULT NULL,
  `sort_order` INTEGER DEFAULT NULL,
  `content` TEXT DEFAULT NULL,
  `visible` INTEGER NOT NULL DEFAULT '1',
  `icon` TEXT DEFAULT NULL,
  `create_time` INTEGER NOT NULL,
  `update_time` INTEGER NOT NULL,
  `operate` TEXT DEFAULT NULL,
  `resource_type` INTEGER NOT NULL DEFAULT '1',
  PRIMARY KEY (id)
);

CREATE TABLE IF NOT EXISTS `resource_member` (
  `id` INTEGER NOT NULL,
  `resource_id` TEXT DEFAULT NULL,
  `relation_id` TEXT DEFAULT NULL,
  `create_time` INTEGER NOT NULL,
  `member_type` TEXT DEFAULT NULL,
  PRIMARY KEY (id)
);

CREATE TABLE IF NOT EXISTS `role` (
  `id` INTEGER NOT NULL,
  `role_id` TEXT NOT NULL DEFAULT '',
  `role_name` TEXT NOT NULL,
  `description` TEXT DEFAULT NULL,
  `sort` INTEGER DEFAULT NULL,
  `status` INTEGER NOT NULL DEFAULT '1',
  `create_time` INTEGER NOT NULL,
  `update_time` INTEGER NOT NULL,
  PRIMARY KEY (id)
);

CREATE TABLE IF NOT EXISTS `role_resource` (
  `resource_id` TEXT NOT NULL,
  `role_id` TEXT NOT NULL,
  PRIMARY KEY (resource_id,role_id)
);

CREATE TABLE IF NOT EXISTS `service_api` (
  `id` INTEGER NOT NULL,
  `api_id` TEXT NOT NULL,
  `api_name` TEXT NOT NULL,
  `service_id` TEXT NOT NULL,
  `parent_id` TEXT DEFAULT NULL,
  `type` TEXT DEFAULT NULL,
  `method` TEXT DEFAULT NULL,
  `resource_path` TEXT DEFAULT NULL,
  `description` TEXT DEFAULT NULL,
  `api_type` INTEGER DEFAULT '1',
  `status` INTEGER NOT NULL DEFAULT '1',
  `request_parameter` TEXT,
  `response_parameter` TEXT,
  `create_time` INTEGER NOT NULL,
  `update_time` INTEGER DEFAULT NULL,
  `body_class` TEXT DEFAULT NULL,
  `result_class` TEXT DEFAULT NULL,
  `class_name` TEXT DEFAULT NULL,
  `class_method` TEXT DEFAULT NULL,
  `header` TEXT DEFAULT NULL,
  PRIMARY KEY (id)
);

CREATE TABLE IF NOT EXISTS `service_generate` (
  `id` INTEGER NOT NULL,
  `generate_id` TEXT NOT NULL,
  `package_name` TEXT NOT NULL,
  `group_id` TEXT NOT NULL,
  `artifact_id` TEXT NOT NULL,
  `version` TEXT NOT NULL,
  `description` TEXT DEFAULT NULL,
  `service_id` TEXT NOT NULL,
  `create_time` INTEGER NOT NULL,
  `update_time` INTEGER DEFAULT NULL,
  PRIMARY KEY (id)
);

CREATE TABLE IF NOT EXISTS `space` (
  `id` INTEGER NOT NULL,
  `space_id` TEXT NOT NULL,
  `space_name` TEXT DEFAULT NULL,
  `description` TEXT DEFAULT NULL,
  `user_id` TEXT DEFAULT NULL,
  `create_time` INTEGER NOT NULL,
  `update_time` INTEGER DEFAULT NULL,
  PRIMARY KEY (id)
);

CREATE TABLE IF NOT EXISTS `sub_dispatch_log` (
  `id` INTEGER NOT NULL,
  `sub_task_id` TEXT NOT NULL,
  `sub_task_name` TEXT DEFAULT NULL,
  `execute_id` TEXT NOT NULL,
  `execute_param` TEXT DEFAULT NULL,
  `status` INTEGER NOT NULL DEFAULT '1',
  `log_id` TEXT NOT NULL,
  `client_ip` TEXT DEFAULT NULL,
  `execute_type` TEXT DEFAULT NULL,
  `update_time` INTEGER NOT NULL,
  `create_time` INTEGER NOT NULL,
  PRIMARY KEY (id)
);

CREATE TABLE IF NOT EXISTS `system_config` (
  `id` INTEGER NOT NULL,
  `config_id` TEXT NOT NULL,
  `config_name` TEXT NOT NULL,
  `parent_id` TEXT DEFAULT NULL,
  `type` INTEGER DEFAULT NULL,
  `config_detail` TEXT,
  `sort` INTEGER DEFAULT NULL,
  `create_time` INTEGER NOT NULL,
  `update_time` INTEGER DEFAULT NULL,
  PRIMARY KEY (id)
);

CREATE TABLE IF NOT EXISTS `task_info` (
  `id` INTEGER NOT NULL,
  `task_id` TEXT NOT NULL,
  `user_id` TEXT DEFAULT NULL,
  `service_id` TEXT DEFAULT NULL,
  `test_case_id` TEXT DEFAULT NULL,
  `task_name` TEXT NOT NULL,
  `description` TEXT DEFAULT NULL,
  `task_config` TEXT DEFAULT NULL,
  `machines` TEXT DEFAULT NULL,
  `create_time` INTEGER NOT NULL,
  `update_time` INTEGER DEFAULT NULL,
  PRIMARY KEY (id)
);

CREATE TABLE IF NOT EXISTS `task_record` (
  `id` INTEGER NOT NULL,
  `record_id` TEXT NOT NULL DEFAULT '',
  `task_id` TEXT NOT NULL DEFAULT '',
  `test_case_id` TEXT NOT NULL DEFAULT '',
  `status` INTEGER NOT NULL DEFAULT '1',
  `task_name` TEXT NOT NULL,
  `task_config` TEXT DEFAULT NULL,
  `machines` TEXT DEFAULT NULL,
  `create_time` INTEGER NOT NULL,
  `update_time` INTEGER DEFAULT NULL,
  `trigger_id` TEXT DEFAULT NULL,
  `percent` INTEGER DEFAULT NULL,
  `type` INTEGER DEFAULT '1',
  `execute_user` TEXT DEFAULT '',
  `user_id` TEXT DEFAULT NULL,
  PRIMARY KEY (id)
);

CREATE TABLE IF NOT EXISTS `test_case` (
  `id` INTEGER NOT NULL,
  `test_case_id` TEXT NOT NULL,
  `author` TEXT DEFAULT NULL,
  `service_id` TEXT DEFAULT NULL,
  `test_case_name` TEXT DEFAULT NULL,
  `description` TEXT DEFAULT NULL,
  `user_id` TEXT DEFAULT NULL,
  `create_time` INTEGER NOT NULL,
  `update_time` INTEGER DEFAULT NULL,
  `case_type` INTEGER DEFAULT '1',
  PRIMARY KEY (id)
);

CREATE TABLE IF NOT EXISTS `test_case_config` (
  `id` INTEGER NOT NULL,
  `config_id` TEXT DEFAULT NULL,
  `union_id` TEXT DEFAULT NULL,
  `parent_id` TEXT DEFAULT NULL,
  `type` INTEGER DEFAULT NULL,
  `param_key` TEXT DEFAULT NULL,
  `param_type` TEXT DEFAULT NULL,
  `param_value` TEXT DEFAULT NULL,
  `description` TEXT DEFAULT NULL,
  `sort_order` INTEGER DEFAULT NULL,
  `create_time` INTEGER NOT NULL,
  `update_time` INTEGER DEFAULT NULL,
  PRIMARY KEY (id)
);

CREATE TABLE IF NOT EXISTS `user` (
  `id` INTEGER NOT NULL,
  `user_id` TEXT NOT NULL,
  `user_name` TEXT NOT NULL,
  `nick_name` TEXT DEFAULT NULL,
  `password` TEXT NOT NULL,
  `salt` TEXT DEFAULT NULL,
  `password_reset_required` INTEGER NOT NULL DEFAULT '0',
  `status` INTEGER NOT NULL DEFAULT '1',
  `create_time` INTEGER NOT NULL,
  `update_time` INTEGER NOT NULL,
  `group_id` TEXT DEFAULT NULL,
  `password_update_time` INTEGER DEFAULT NULL,
  `last_login_time` INTEGER DEFAULT NULL,
  `last_login_ip` TEXT DEFAULT NULL,
  `lock_until` INTEGER DEFAULT NULL,
  `password_expire_time` INTEGER DEFAULT NULL,
  `mfa_enabled` INTEGER NOT NULL DEFAULT '0',
  `mfa_secret` TEXT DEFAULT NULL,
  `mfa_last_used_step` INTEGER DEFAULT NULL,
  PRIMARY KEY (id)
);

CREATE TABLE IF NOT EXISTS `user_role` (
  `user_id` TEXT NOT NULL DEFAULT '',
  `role_id` TEXT NOT NULL DEFAULT '',
  PRIMARY KEY (user_id,role_id)
);

CREATE TABLE IF NOT EXISTS `windy_group` (
  `id` INTEGER NOT NULL,
  `group_id` TEXT NOT NULL,
  `group_name` TEXT NOT NULL,
  `description` TEXT DEFAULT NULL,
  `create_time` INTEGER NOT NULL,
  `update_time` INTEGER NOT NULL,
  `parent_id` TEXT DEFAULT NULL,
  PRIMARY KEY (id)
);

CREATE TABLE IF NOT EXISTS `work_task` (
  `id` INTEGER NOT NULL,
  `task_id` TEXT NOT NULL,
  `task_name` TEXT DEFAULT NULL,
  `description` TEXT DEFAULT NULL,
  `related_id` TEXT DEFAULT NULL,
  `related_type` INTEGER DEFAULT NULL,
  `creator` TEXT DEFAULT NULL,
  `create_time` INTEGER NOT NULL,
  `update_time` INTEGER DEFAULT NULL,
  `status` INTEGER NOT NULL DEFAULT '1',
  `workload` INTEGER DEFAULT NULL,
  `complete_time` INTEGER DEFAULT NULL,
  PRIMARY KEY (id)
);

CREATE TABLE IF NOT EXISTS `approval_request` (
  `id` INTEGER NOT NULL,
  `request_id` TEXT NOT NULL,
  `record_id` TEXT NOT NULL,
  `node_id` TEXT DEFAULT NULL,
  `history_id` TEXT DEFAULT NULL,
  `approver` TEXT DEFAULT NULL,
  `approve_status` INTEGER DEFAULT NULL,
  `comment` TEXT DEFAULT NULL,
  `create_time` INTEGER NOT NULL,
  `update_time` INTEGER DEFAULT NULL,
  PRIMARY KEY (id)
);

CREATE TABLE IF NOT EXISTS `case_global_context` (
  `id` INTEGER NOT NULL,
  `union_id` TEXT NOT NULL,
  `param_key` TEXT NOT NULL,
  `param_value` TEXT DEFAULT NULL,
  `create_time` INTEGER NOT NULL,
  `update_time` INTEGER DEFAULT NULL,
  PRIMARY KEY (id)
);

CREATE TABLE IF NOT EXISTS `api_token` (
  `id` INTEGER NOT NULL,
  `token_id` TEXT NOT NULL,
  `user_id` TEXT NOT NULL,
  `token_name` TEXT DEFAULT NULL,
  `token_hash` TEXT NOT NULL,
  `scope_type` INTEGER NOT NULL DEFAULT '1',
  `scope_resources` TEXT DEFAULT NULL,
  `scope_operate` TEXT DEFAULT NULL,
  `expire_time` INTEGER DEFAULT NULL,
  `status` INTEGER NOT NULL DEFAULT '1',
  `create_time` INTEGER NOT NULL,
  `last_used_time` INTEGER DEFAULT NULL,
  PRIMARY KEY (id)
);

CREATE TABLE IF NOT EXISTS `user_identity` (
  `id` INTEGER NOT NULL,
  `user_id` TEXT NOT NULL,
  `provider_type` TEXT NOT NULL,
  `provider_id` TEXT NOT NULL,
  `external_id` TEXT NOT NULL,
  `display_name` TEXT DEFAULT NULL,
  `create_time` INTEGER NOT NULL,
  `update_time` INTEGER DEFAULT NULL,
  PRIMARY KEY (id)
);

CREATE TABLE IF NOT EXISTS `pipeline_artifact` (
  `id` INTEGER NOT NULL,
  `artifact_id` TEXT NOT NULL,
  `service_id` TEXT NOT NULL,
  `version` TEXT NOT NULL,
  `type` TEXT NOT NULL DEFAULT 'JAR',
  `digest` TEXT DEFAULT NULL,
  `size` INTEGER DEFAULT NULL,
  `repo_url` TEXT DEFAULT NULL,
  `file_path` TEXT DEFAULT NULL,
  `image_name` TEXT DEFAULT NULL,
  `commit_id` TEXT DEFAULT NULL,
  `commit_user` TEXT DEFAULT NULL,
  `commit_message` TEXT DEFAULT NULL,
  `branch` TEXT DEFAULT NULL,
  `pipeline_id` TEXT DEFAULT NULL,
  `pipeline_name` TEXT DEFAULT NULL,
  `history_id` TEXT DEFAULT NULL,
  `change_id` TEXT DEFAULT NULL,
  `change_name` TEXT DEFAULT NULL,
  `relation_type` TEXT DEFAULT NULL,
  `relation_id` TEXT DEFAULT NULL,
  `relation_name` TEXT DEFAULT NULL,
  `status` INTEGER NOT NULL DEFAULT '1',
  `create_time` INTEGER NOT NULL,
  `update_time` INTEGER DEFAULT NULL,
  PRIMARY KEY (id)
);

CREATE TABLE IF NOT EXISTS `pipeline_deployment` (
  `id` INTEGER NOT NULL,
  `deployment_id` TEXT NOT NULL,
  `service_id` TEXT NOT NULL,
  `stage` TEXT NOT NULL,
  `artifact_id` TEXT NOT NULL,
  `artifact_version` TEXT NOT NULL,
  `artifact_type` TEXT DEFAULT NULL,
  `artifact_digest` TEXT DEFAULT NULL,
  `status` INTEGER NOT NULL DEFAULT '1',
  `deploy_time` INTEGER DEFAULT NULL,
  `operator` TEXT DEFAULT NULL,
  `history_id` TEXT DEFAULT NULL,
  `create_time` INTEGER NOT NULL,
  `update_time` INTEGER DEFAULT NULL,
  PRIMARY KEY (id)
);

CREATE TABLE IF NOT EXISTS `audit_log` (
  `id` INTEGER NOT NULL,
  `event_id` TEXT NOT NULL,
  `trace_id` TEXT DEFAULT NULL,
  `category` TEXT NOT NULL,
  `action` TEXT NOT NULL,
  `outcome` TEXT NOT NULL,
  `risk_level` TEXT NOT NULL,
  `actor_id` TEXT DEFAULT NULL,
  `actor_name` TEXT DEFAULT NULL,
  `actor_type` TEXT DEFAULT NULL,
  `client_ip` TEXT DEFAULT NULL,
  `user_agent` TEXT DEFAULT NULL,
  `request_method` TEXT DEFAULT NULL,
  `request_uri` TEXT DEFAULT NULL,
  `target_type` TEXT DEFAULT NULL,
  `target_id` TEXT DEFAULT NULL,
  `target_name` TEXT DEFAULT NULL,
  `error_code` TEXT DEFAULT NULL,
  `error_message` TEXT DEFAULT NULL,
  `detail` TEXT,
  `duration_ms` INTEGER DEFAULT NULL,
  `create_time` INTEGER NOT NULL,
  PRIMARY KEY (id)
);

CREATE TABLE IF NOT EXISTS `user_password_history` (
  `id` INTEGER NOT NULL,
  `user_id` TEXT NOT NULL,
  `password_hash` TEXT NOT NULL,
  `create_time` INTEGER NOT NULL,
  PRIMARY KEY (id)
);

CREATE TABLE IF NOT EXISTS `password_reset_request` (
  `id` INTEGER NOT NULL,
  `request_id` TEXT NOT NULL,
  `user_id` TEXT NOT NULL,
  `user_name` TEXT NOT NULL,
  `status` INTEGER NOT NULL DEFAULT '0',
  `request_ip` TEXT DEFAULT NULL,
  `handle_by` TEXT DEFAULT NULL,
  `handle_by_name` TEXT DEFAULT NULL,
  `remark` TEXT DEFAULT NULL,
  `create_time` INTEGER NOT NULL,
  `update_time` INTEGER NOT NULL,
  PRIMARY KEY (id)
);

CREATE TABLE IF NOT EXISTS `pipeline_pr` (
  `id` INTEGER NOT NULL,
  `pr_id` TEXT NOT NULL,
  `service_id` TEXT NOT NULL,
  `change_id` TEXT DEFAULT NULL,
  `platform` TEXT NOT NULL DEFAULT '',
  `repo_full_name` TEXT NOT NULL DEFAULT '',
  `pr_number` INTEGER NOT NULL DEFAULT '0',
  `title` TEXT DEFAULT NULL,
  `description` TEXT,
  `source_branch` TEXT NOT NULL DEFAULT '',
  `target_branch` TEXT NOT NULL DEFAULT '',
  `author` TEXT DEFAULT NULL,
  `pr_url` TEXT DEFAULT NULL,
  `state` TEXT NOT NULL DEFAULT 'OPEN',
  `review_status` TEXT NOT NULL DEFAULT 'PENDING',
  `required_cr_count` INTEGER NOT NULL DEFAULT '1',
  `approved_count` INTEGER NOT NULL DEFAULT '0',
  `approvers` TEXT DEFAULT NULL,
  `head_sha` TEXT DEFAULT NULL,
  `merge_commit_sha` TEXT DEFAULT NULL,
  `draft` INTEGER NOT NULL DEFAULT '0',
  `create_tag` INTEGER NOT NULL DEFAULT '0',
  `delete_source_branch` INTEGER NOT NULL DEFAULT '0',
  `tag_name` TEXT DEFAULT NULL,
  `pipeline_id` TEXT DEFAULT NULL,
  `pipeline_history_id` TEXT DEFAULT NULL,
  `last_operator` TEXT DEFAULT NULL,
  `last_action` TEXT DEFAULT NULL,
  `last_message` TEXT DEFAULT NULL,
  `last_action_time` INTEGER DEFAULT NULL,
  `merged_by` TEXT DEFAULT NULL,
  `merged_time` INTEGER DEFAULT NULL,
  `closed_by` TEXT DEFAULT NULL,
  `closed_time` INTEGER DEFAULT NULL,
  `last_sync_time` INTEGER DEFAULT NULL,
  `create_user` TEXT DEFAULT NULL,
  `create_time` INTEGER NOT NULL,
  `update_time` INTEGER DEFAULT NULL,
  PRIMARY KEY (id)
);

CREATE TABLE IF NOT EXISTS `webhook_delivery` (
  `id` INTEGER NOT NULL,
  `delivery_id` TEXT NOT NULL,
  `platform` TEXT NOT NULL DEFAULT '',
  `event_type` TEXT DEFAULT NULL,
  `status` TEXT DEFAULT NULL,
  `message` TEXT DEFAULT NULL,
  `create_time` INTEGER NOT NULL,
  `update_time` INTEGER DEFAULT NULL,
  PRIMARY KEY (id)
);


CREATE INDEX IF NOT EXISTS `bind_branch_idx_pipeline_id` ON `bind_branch` (pipeline_id);
CREATE INDEX IF NOT EXISTS `bind_branch_idx_bind_id` ON `bind_branch` (bind_id);
CREATE UNIQUE INDEX IF NOT EXISTS `bug_uk_bug_id` ON `bug` (bug_id);
CREATE INDEX IF NOT EXISTS `bug_idx_space_status_create` ON `bug` (space_id,status,create_time);
CREATE INDEX IF NOT EXISTS `bug_idx_acceptor_status` ON `bug` (acceptor,status);
CREATE INDEX IF NOT EXISTS `bug_idx_iteration_id` ON `bug` (iteration_id);
CREATE INDEX IF NOT EXISTS `bug_idx_bug_parent_id` ON `bug` (parent_id);
CREATE INDEX IF NOT EXISTS `bug_idx_bug_space_expect` ON `bug` (space_id,expect_time);
CREATE UNIQUE INDEX IF NOT EXISTS `code_change_uk_change_id` ON `code_change` (change_id);
CREATE UNIQUE INDEX IF NOT EXISTS `code_change_uk_service_id_change_branch` ON `code_change` (service_id,change_branch);
CREATE INDEX IF NOT EXISTS `code_change_idx_relation_id_type` ON `code_change` (relation_id,relation_type);
CREATE INDEX IF NOT EXISTS `comment_idx_relative_create` ON `comment` (relative_id,create_time);
CREATE UNIQUE INDEX IF NOT EXISTS `demand_uk_demand_id` ON `demand` (demand_id);
CREATE INDEX IF NOT EXISTS `demand_idx_space_status_create` ON `demand` (space_id,status,create_time);
CREATE INDEX IF NOT EXISTS `demand_idx_iteration_id` ON `demand` (iteration_id);
CREATE INDEX IF NOT EXISTS `demand_idx_proposer` ON `demand` (proposer);
CREATE INDEX IF NOT EXISTS `demand_idx_demand_parent_id` ON `demand` (parent_id);
CREATE INDEX IF NOT EXISTS `demand_idx_demand_space_expect` ON `demand` (space_id,expect_time);
CREATE UNIQUE INDEX IF NOT EXISTS `dispatch_log_uk_log_id` ON `dispatch_log` (log_id);
CREATE INDEX IF NOT EXISTS `dispatch_log_idx_log_status_create_time` ON `dispatch_log` (log_status,create_time);
CREATE INDEX IF NOT EXISTS `dispatch_log_idx_create_time` ON `dispatch_log` (create_time);
CREATE UNIQUE INDEX IF NOT EXISTS `environment_uk_env_id` ON `environment` (env_id);
CREATE UNIQUE INDEX IF NOT EXISTS `environment_uk_env_code` ON `environment` (env_code);
CREATE INDEX IF NOT EXISTS `environment_idx_env_category_status` ON `environment` (env_category,env_status);
CREATE INDEX IF NOT EXISTS `environment_idx_env_baseline` ON `environment` (baseline_env_id);
CREATE INDEX IF NOT EXISTS `environment_idx_env_owner` ON `environment` (owner_id);
CREATE UNIQUE INDEX IF NOT EXISTS `environment_app_uk_env_service` ON `environment_app` (env_id,service_id);
CREATE UNIQUE INDEX IF NOT EXISTS `environment_deploy_record_uk_record_id` ON `environment_deploy_record` (record_id);
CREATE INDEX IF NOT EXISTS `environment_deploy_record_idx_env_deploy_env` ON `environment_deploy_record` (env_id);
CREATE UNIQUE INDEX IF NOT EXISTS `environment_member_uk_env_user` ON `environment_member` (env_id,user_id);
CREATE INDEX IF NOT EXISTS `environment_member_idx_env_member_user` ON `environment_member` (user_id);
CREATE UNIQUE INDEX IF NOT EXISTS `environment_port_uk_env_port_service` ON `environment_port` (env_id,service_id);
CREATE UNIQUE INDEX IF NOT EXISTS `environment_port_uk_env_port` ON `environment_port` (env_id,port);
CREATE INDEX IF NOT EXISTS `environment_renew_log_idx_env_renew_env` ON `environment_renew_log` (env_id);
CREATE UNIQUE INDEX IF NOT EXISTS `environment_variable_uk_variable_id` ON `environment_variable` (variable_id);
CREATE UNIQUE INDEX IF NOT EXISTS `environment_variable_uk_env_var_key` ON `environment_variable` (env_id,var_key);
CREATE UNIQUE INDEX IF NOT EXISTS `execute_point_uk_point_id` ON `execute_point` (point_id);
CREATE INDEX IF NOT EXISTS `execute_point_idx_feature_id` ON `execute_point` (feature_id);
CREATE INDEX IF NOT EXISTS `execute_point_idx_template_id` ON `execute_point` (template_id);
CREATE UNIQUE INDEX IF NOT EXISTS `execute_record_uk_execute_record_id` ON `execute_record` (execute_record_id);
CREATE INDEX IF NOT EXISTS `execute_record_idx_history_id` ON `execute_record` (history_id);
CREATE UNIQUE INDEX IF NOT EXISTS `execute_template_uk_template_id` ON `execute_template` (template_id);
CREATE INDEX IF NOT EXISTS `feature_history_idx_record_id` ON `feature_history` (record_id);
CREATE INDEX IF NOT EXISTS `feature_history_idx_history_id` ON `feature_history` (history_id);
CREATE INDEX IF NOT EXISTS `feature_history_idx_feature_id` ON `feature_history` (feature_id);
CREATE INDEX IF NOT EXISTS `feature_history_idx_create_time` ON `feature_history` (create_time);
CREATE UNIQUE INDEX IF NOT EXISTS `feature_info_uk_feature_id` ON `feature_info` (feature_id);
CREATE INDEX IF NOT EXISTS `feature_info_idx_test_case_id` ON `feature_info` (test_case_id);
CREATE UNIQUE INDEX IF NOT EXISTS `generate_record_uk_service_id_version` ON `generate_record` (service_id,version);
CREATE UNIQUE INDEX IF NOT EXISTS `iteration_uk_iteration_id` ON `iteration` (iteration_id);
CREATE INDEX IF NOT EXISTS `iteration_idx_space_status` ON `iteration` (space_id,status);
CREATE INDEX IF NOT EXISTS `metric_alert_rule_idx_metric_id` ON `metric_alert_rule` (metric_id);
CREATE UNIQUE INDEX IF NOT EXISTS `metric_definition_uk_metric_id` ON `metric_definition` (metric_id);
CREATE INDEX IF NOT EXISTS `metric_result_idx_tag_result_create` ON `metric_result` (tag,result_name,create_time);
CREATE UNIQUE INDEX IF NOT EXISTS `microservice_uk_service_name` ON `microservice` (service_name);
CREATE UNIQUE INDEX IF NOT EXISTS `microservice_uk_service_id` ON `microservice` (service_id);
CREATE UNIQUE INDEX IF NOT EXISTS `node_bind_uk_node_id` ON `node_bind` (node_id);
CREATE UNIQUE INDEX IF NOT EXISTS `node_config_uk_config_id` ON `node_config` (config_id);
CREATE UNIQUE INDEX IF NOT EXISTS `node_record_uk_history_node` ON `node_record` (history_id,node_id);
CREATE INDEX IF NOT EXISTS `node_record_idx_record_id` ON `node_record` (record_id);
CREATE INDEX IF NOT EXISTS `node_record_idx_node_id` ON `node_record` (node_id);
CREATE UNIQUE INDEX IF NOT EXISTS `optimistic_lock_uk_biz_code` ON `optimistic_lock` (biz_code);
CREATE UNIQUE INDEX IF NOT EXISTS `pipeline_uk_pipeline_id` ON `pipeline` (pipeline_id);
CREATE INDEX IF NOT EXISTS `pipeline_idx_service_id` ON `pipeline` (service_id);
CREATE UNIQUE INDEX IF NOT EXISTS `pipeline_action_uk_action_id` ON `pipeline_action` (action_id);
CREATE INDEX IF NOT EXISTS `pipeline_action_idx_node_id` ON `pipeline_action` (node_id);
CREATE UNIQUE INDEX IF NOT EXISTS `pipeline_action_env_uk_pipeline_action_env_id` ON `pipeline_action_env` (env_id);
CREATE UNIQUE INDEX IF NOT EXISTS `pipeline_action_env_var_uk_pipeline_action_env_var_key` ON `pipeline_action_env_var` (env_id,var_key);
CREATE UNIQUE INDEX IF NOT EXISTS `pipeline_history_uk_history_id` ON `pipeline_history` (history_id);
CREATE INDEX IF NOT EXISTS `pipeline_history_idx_pipeline_id_create_time` ON `pipeline_history` (pipeline_id,create_time);
CREATE INDEX IF NOT EXISTS `pipeline_history_idx_create_time` ON `pipeline_history` (create_time);
CREATE UNIQUE INDEX IF NOT EXISTS `pipeline_node_uk_node_id` ON `pipeline_node` (node_id);
CREATE INDEX IF NOT EXISTS `pipeline_node_idx_pipeline_id` ON `pipeline_node` (pipeline_id);
CREATE INDEX IF NOT EXISTS `pipeline_stage_idx_pipeline_id_type` ON `pipeline_stage` (pipeline_id,type);
CREATE INDEX IF NOT EXISTS `pipeline_stage_idx_stage_id` ON `pipeline_stage` (stage_id);
CREATE UNIQUE INDEX IF NOT EXISTS `pipeline_template_uk_template_id` ON `pipeline_template` (template_id);
CREATE INDEX IF NOT EXISTS `pipeline_template_idx_template_stage` ON `pipeline_template` (stage);
CREATE INDEX IF NOT EXISTS `pipeline_template_idx_template_name` ON `pipeline_template` (template_name);
CREATE UNIQUE INDEX IF NOT EXISTS `pipeline_service_binding_uk_service_stage` ON `pipeline_service_binding` (service_id,stage);
CREATE UNIQUE INDEX IF NOT EXISTS `plugin_info_uk_plugin_id` ON `plugin_info` (plugin_id);
CREATE INDEX IF NOT EXISTS `plugin_info_idx_plugin_name_status` ON `plugin_info` (plugin_name,status);
CREATE INDEX IF NOT EXISTS `plugin_info_idx_status` ON `plugin_info` (status);
CREATE UNIQUE INDEX IF NOT EXISTS `publish_bind_uk_service_id_branch` ON `publish_bind` (service_id,branch);
CREATE INDEX IF NOT EXISTS `publish_bind_idx_publish_id` ON `publish_bind` (publish_id);
CREATE UNIQUE INDEX IF NOT EXISTS `resource_uk_resource_id` ON `resource` (resource_id);
CREATE INDEX IF NOT EXISTS `resource_member_idx_resource_member_type` ON `resource_member` (resource_id,member_type);
CREATE INDEX IF NOT EXISTS `resource_member_idx_relation_member_type` ON `resource_member` (relation_id,member_type);
CREATE UNIQUE INDEX IF NOT EXISTS `role_uk_role_id` ON `role` (role_id);
CREATE INDEX IF NOT EXISTS `role_resource_idx_role_id` ON `role_resource` (role_id);
CREATE INDEX IF NOT EXISTS `service_api_idx_service_id` ON `service_api` (service_id);
CREATE UNIQUE INDEX IF NOT EXISTS `service_api_uk_api_id` ON `service_api` (api_id);
CREATE UNIQUE INDEX IF NOT EXISTS `space_uk_space_id` ON `space` (space_id);
CREATE UNIQUE INDEX IF NOT EXISTS `sub_dispatch_log_uk_log_execute` ON `sub_dispatch_log` (log_id,execute_id);
CREATE UNIQUE INDEX IF NOT EXISTS `system_config_uk_config_name` ON `system_config` (config_name);
CREATE UNIQUE INDEX IF NOT EXISTS `task_info_uk_task_id` ON `task_info` (task_id);
CREATE INDEX IF NOT EXISTS `task_info_idx_service_id` ON `task_info` (service_id);
CREATE UNIQUE INDEX IF NOT EXISTS `task_record_uk_record_id` ON `task_record` (record_id);
CREATE INDEX IF NOT EXISTS `task_record_idx_task_id` ON `task_record` (task_id);
CREATE INDEX IF NOT EXISTS `task_record_idx_trigger_id` ON `task_record` (trigger_id);
CREATE INDEX IF NOT EXISTS `task_record_idx_user_type_update` ON `task_record` (user_id,type,update_time);
CREATE INDEX IF NOT EXISTS `task_record_idx_create_time` ON `task_record` (create_time);
CREATE UNIQUE INDEX IF NOT EXISTS `test_case_uk_test_case_id` ON `test_case` (test_case_id);
CREATE INDEX IF NOT EXISTS `test_case_idx_service_id` ON `test_case` (service_id);
CREATE INDEX IF NOT EXISTS `test_case_config_idx_union_id` ON `test_case_config` (union_id);
CREATE INDEX IF NOT EXISTS `test_case_config_idx_config_id` ON `test_case_config` (config_id);
CREATE UNIQUE INDEX IF NOT EXISTS `user_uk_user_id` ON `user` (user_id);
CREATE UNIQUE INDEX IF NOT EXISTS `user_uk_user_name` ON `user` (user_name);
CREATE INDEX IF NOT EXISTS `user_role_idx_role_id` ON `user_role` (role_id);
CREATE UNIQUE INDEX IF NOT EXISTS `windy_group_uk_group_id` ON `windy_group` (group_id);
CREATE UNIQUE INDEX IF NOT EXISTS `work_task_uk_task_id` ON `work_task` (task_id);
CREATE INDEX IF NOT EXISTS `work_task_idx_creator_status` ON `work_task` (creator,status);
CREATE UNIQUE INDEX IF NOT EXISTS `approval_request_uk_approval_record_id` ON `approval_request` (record_id);
CREATE INDEX IF NOT EXISTS `approval_request_idx_approval_history_id` ON `approval_request` (history_id);
CREATE INDEX IF NOT EXISTS `approval_request_idx_approver_status` ON `approval_request` (approver,approve_status);
CREATE UNIQUE INDEX IF NOT EXISTS `case_global_context_uk_case_global_param` ON `case_global_context` (union_id, param_key);
CREATE UNIQUE INDEX IF NOT EXISTS `api_token_uk_api_token_id` ON `api_token` (token_id);
CREATE UNIQUE INDEX IF NOT EXISTS `api_token_uk_api_token_hash` ON `api_token` (token_hash);
CREATE INDEX IF NOT EXISTS `api_token_idx_api_token_user_id` ON `api_token` (user_id);
CREATE UNIQUE INDEX IF NOT EXISTS `user_identity_uk_user_identity_external` ON `user_identity` (provider_id, external_id);
CREATE INDEX IF NOT EXISTS `user_identity_idx_user_identity_user_id` ON `user_identity` (user_id);
CREATE UNIQUE INDEX IF NOT EXISTS `pipeline_artifact_uk_artifact_id` ON `pipeline_artifact` (artifact_id);
CREATE INDEX IF NOT EXISTS `pipeline_artifact_idx_artifact_service` ON `pipeline_artifact` (service_id,type,status);
CREATE INDEX IF NOT EXISTS `pipeline_artifact_idx_artifact_history` ON `pipeline_artifact` (history_id);
CREATE INDEX IF NOT EXISTS `pipeline_artifact_idx_artifact_change` ON `pipeline_artifact` (change_id);
CREATE UNIQUE INDEX IF NOT EXISTS `pipeline_deployment_uk_deployment_id` ON `pipeline_deployment` (deployment_id);
CREATE INDEX IF NOT EXISTS `pipeline_deployment_idx_deployment_service_stage` ON `pipeline_deployment` (service_id,stage);
CREATE INDEX IF NOT EXISTS `pipeline_deployment_idx_deployment_artifact` ON `pipeline_deployment` (artifact_id);
CREATE UNIQUE INDEX IF NOT EXISTS `audit_log_uk_audit_event_id` ON `audit_log` (event_id);
CREATE INDEX IF NOT EXISTS `audit_log_idx_audit_create_time` ON `audit_log` (create_time);
CREATE INDEX IF NOT EXISTS `audit_log_idx_audit_actor` ON `audit_log` (actor_id,create_time);
CREATE INDEX IF NOT EXISTS `audit_log_idx_audit_category_action` ON `audit_log` (category,action);
CREATE INDEX IF NOT EXISTS `audit_log_idx_audit_outcome` ON `audit_log` (outcome);
CREATE INDEX IF NOT EXISTS `user_password_history_idx_pwd_history_user_time` ON `user_password_history` (user_id,create_time);
CREATE UNIQUE INDEX IF NOT EXISTS `password_reset_request_uk_request_id` ON `password_reset_request` (request_id);
CREATE INDEX IF NOT EXISTS `password_reset_request_idx_request_user_id` ON `password_reset_request` (user_id);
CREATE INDEX IF NOT EXISTS `password_reset_request_idx_request_status` ON `password_reset_request` (status);
CREATE UNIQUE INDEX IF NOT EXISTS `pipeline_pr_uk_pr_id` ON `pipeline_pr` (pr_id);
CREATE UNIQUE INDEX IF NOT EXISTS `pipeline_pr_uk_pr_repo_number` ON `pipeline_pr` (platform,repo_full_name,pr_number);
CREATE INDEX IF NOT EXISTS `pipeline_pr_idx_pr_service_state` ON `pipeline_pr` (service_id,state);
CREATE INDEX IF NOT EXISTS `pipeline_pr_idx_pr_source_branch` ON `pipeline_pr` (service_id,source_branch);
CREATE INDEX IF NOT EXISTS `pipeline_pr_idx_pr_history` ON `pipeline_pr` (pipeline_history_id);
CREATE INDEX IF NOT EXISTS `pipeline_pr_idx_pr_pipeline` ON `pipeline_pr` (pipeline_id);
CREATE INDEX IF NOT EXISTS `pipeline_pr_idx_pr_change` ON `pipeline_pr` (change_id);
CREATE UNIQUE INDEX IF NOT EXISTS `webhook_delivery_uk_platform_delivery` ON `webhook_delivery` (platform,delivery_id);
CREATE INDEX IF NOT EXISTS `webhook_delivery_idx_delivery_create_time` ON `webhook_delivery` (create_time);
