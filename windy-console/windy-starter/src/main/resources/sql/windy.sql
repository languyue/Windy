-- MySQL dump 10.13  Distrib 8.4.13, for Linux (aarch64)
--
-- Host: localhost    Database: windy
-- ------------------------------------------------------
-- Server version	8.4.13

/*!40101 SET @OLD_CHARACTER_SET_CLIENT=@@CHARACTER_SET_CLIENT */;
/*!40101 SET @OLD_CHARACTER_SET_RESULTS=@@CHARACTER_SET_RESULTS */;
/*!40101 SET @OLD_COLLATION_CONNECTION=@@COLLATION_CONNECTION */;
/*!50503 SET NAMES utf8mb4 */;
/*!40103 SET @OLD_TIME_ZONE=@@TIME_ZONE */;
/*!40103 SET TIME_ZONE='+00:00' */;
/*!40014 SET @OLD_UNIQUE_CHECKS=@@UNIQUE_CHECKS, UNIQUE_CHECKS=0 */;
/*!40014 SET @OLD_FOREIGN_KEY_CHECKS=@@FOREIGN_KEY_CHECKS, FOREIGN_KEY_CHECKS=0 */;
/*!40101 SET @OLD_SQL_MODE=@@SQL_MODE, SQL_MODE='NO_AUTO_VALUE_ON_ZERO' */;
/*!40111 SET @OLD_SQL_NOTES=@@SQL_NOTES, SQL_NOTES=0 */;

--
-- Table structure for table `api_token`
--

DROP TABLE IF EXISTS `api_token`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `api_token` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `token_id` varchar(64) NOT NULL COMMENT 'token标识',
  `user_id` varchar(64) NOT NULL COMMENT '归属用户ID',
  `token_name` varchar(128) DEFAULT NULL COMMENT 'token名称',
  `token_hash` varchar(128) NOT NULL COMMENT 'token明文的SHA-256摘要',
  `scope_type` int NOT NULL DEFAULT '1' COMMENT '授权范围 1 跟随用户 2 指定资源',
  `scope_resources` varchar(2048) DEFAULT NULL COMMENT '指定资源ID，逗号分隔',
  `scope_operate` varchar(256) DEFAULT NULL COMMENT '允许的操作方法，逗号分隔，NULL不限制',
  `expire_time` bigint DEFAULT NULL COMMENT '过期时间戳(毫秒)',
  `status` int NOT NULL DEFAULT '1' COMMENT '状态 1 正常 0 已吊销',
  `create_time` bigint NOT NULL COMMENT '创建时间戳(毫秒)',
  `last_used_time` bigint DEFAULT NULL COMMENT '最近使用时间戳(毫秒)',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_api_token_id` (`token_id`),
  UNIQUE KEY `uk_api_token_hash` (`token_hash`),
  KEY `idx_api_token_user_id` (`user_id`)
) ENGINE=InnoDB AUTO_INCREMENT=2136367933121478658 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='用户API访问凭证';
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Dumping data for table `api_token`
--

LOCK TABLES `api_token` WRITE;
/*!40000 ALTER TABLE `api_token` DISABLE KEYS */;
INSERT INTO `api_token` VALUES (2136364967798882306,'fece3040ac294800b7921a7c2661a579','d595a3d55b4e47978dd25cb8acb3e753','触发用例执行','814b3723f2edd5af778589942403def03aa14f16f2e7af2fa783a9cfed302f82',2,'perm:849f4797aa3f39bf5a3636264ee2dfa2,perm:833e3c79a556eaceb3deb24185051a02',NULL,1805960074720,1,1798184074721,1798184468368),(2136367933121478657,'25133f624898489c830cd5e5daf58952','d595a3d55b4e47978dd25cb8acb3e753','触发用例执行','d60debd8ee642a94248512107a31ecbbe40a11cc44a55897921593811e45259a',2,'perm:833e3c79a556eaceb3deb24185051a02,perm:849f4797aa3f39bf5a3636264ee2dfa2',NULL,1829720781709,1,1798184781709,1798190367361);
/*!40000 ALTER TABLE `api_token` ENABLE KEYS */;
UNLOCK TABLES;

--
-- Table structure for table `approval_request`
--

DROP TABLE IF EXISTS `approval_request`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `approval_request` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `request_id` varchar(64) NOT NULL COMMENT '审批工单Id',
  `record_id` varchar(64) NOT NULL COMMENT '被审批的节点执行记录Id',
  `node_id` varchar(64) DEFAULT NULL COMMENT '流水线节点Id',
  `history_id` varchar(64) DEFAULT NULL COMMENT '所属流水线记录Id',
  `approver` varchar(64) DEFAULT NULL COMMENT '审批人',
  `approve_status` int DEFAULT NULL COMMENT '审批结论，取ProcessStatus',
  `comment` varchar(512) DEFAULT NULL COMMENT '审批意见',
  `create_time` bigint NOT NULL COMMENT '创建时间',
  `update_time` bigint DEFAULT NULL COMMENT '修改时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_approval_record_id` (`record_id`),
  KEY `idx_approval_history_id` (`history_id`),
  KEY `idx_approver_status` (`approver`,`approve_status`)
) ENGINE=InnoDB AUTO_INCREMENT=2134996538926903298 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Dumping data for table `approval_request`
--

LOCK TABLES `approval_request` WRITE;
/*!40000 ALTER TABLE `approval_request` DISABLE KEYS */;
/*!40000 ALTER TABLE `approval_request` ENABLE KEYS */;
UNLOCK TABLES;

--
-- Table structure for table `audit_log`
--

DROP TABLE IF EXISTS `audit_log`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `audit_log` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `event_id` varchar(64) NOT NULL COMMENT '事件唯一标识',
  `trace_id` varchar(64) DEFAULT NULL COMMENT '链路追踪ID',
  `category` varchar(32) NOT NULL COMMENT '事件类别 AUTH/ADMIN/AUTHORIZATION/SYSTEM',
  `action` varchar(64) NOT NULL COMMENT '事件动作',
  `outcome` varchar(16) NOT NULL COMMENT '结果 SUCCESS/FAILURE/DENIED',
  `risk_level` varchar(16) NOT NULL COMMENT '风险级别 LOW/MEDIUM/HIGH',
  `actor_id` varchar(64) DEFAULT NULL COMMENT '操作人ID',
  `actor_name` varchar(255) DEFAULT NULL COMMENT '操作人名称',
  `actor_type` varchar(16) DEFAULT NULL COMMENT '操作人类型 USER/API_TOKEN/ANONYMOUS/SYSTEM',
  `client_ip` varchar(64) DEFAULT NULL COMMENT '客户端IP',
  `user_agent` varchar(512) DEFAULT NULL COMMENT '客户端User-Agent',
  `request_method` varchar(16) DEFAULT NULL COMMENT 'HTTP方法',
  `request_uri` varchar(512) DEFAULT NULL COMMENT '请求URI',
  `target_type` varchar(64) DEFAULT NULL COMMENT '操作对象类型',
  `target_id` varchar(128) DEFAULT NULL COMMENT '操作对象ID',
  `target_name` varchar(255) DEFAULT NULL COMMENT '操作对象名称',
  `error_code` varchar(64) DEFAULT NULL COMMENT '错误码',
  `error_message` varchar(1024) DEFAULT NULL COMMENT '错误信息',
  `detail` text COMMENT '事件详情(脱敏JSON)',
  `duration_ms` bigint DEFAULT NULL COMMENT '耗时毫秒',
  `create_time` bigint NOT NULL COMMENT '创建时间戳(毫秒)',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_audit_event_id` (`event_id`),
  KEY `idx_audit_create_time` (`create_time`),
  KEY `idx_audit_actor` (`actor_id`,`create_time`),
  KEY `idx_audit_category_action` (`category`,`action`),
  KEY `idx_audit_outcome` (`outcome`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='系统审计日志';
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Dumping data for table `audit_log`
--

LOCK TABLES `audit_log` WRITE;
/*!40000 ALTER TABLE `audit_log` DISABLE KEYS */;
/*!40000 ALTER TABLE `audit_log` ENABLE KEYS */;
UNLOCK TABLES;

--
-- Table structure for table `bind_branch`
--

DROP TABLE IF EXISTS `bind_branch`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `bind_branch` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `bind_id` varchar(64) NOT NULL COMMENT '绑定Id',
  `git_branch` varchar(100) NOT NULL COMMENT '绑定分支',
  `git_url` varchar(2000) NOT NULL COMMENT 'git地址',
  `pipeline_id` varchar(64) NOT NULL COMMENT '流水线Id',
  `is_choose` int NOT NULL COMMENT '是否被选中',
  `create_time` bigint NOT NULL COMMENT '创建时间',
  `update_time` bigint DEFAULT NULL COMMENT '更新时间',
  PRIMARY KEY (`id`),
  KEY `idx_pipeline_id` (`pipeline_id`),
  KEY `idx_bind_id` (`bind_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Dumping data for table `bind_branch`
--

LOCK TABLES `bind_branch` WRITE;
/*!40000 ALTER TABLE `bind_branch` DISABLE KEYS */;
/*!40000 ALTER TABLE `bind_branch` ENABLE KEYS */;
UNLOCK TABLES;

--
-- Table structure for table `bug`
--

DROP TABLE IF EXISTS `bug`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `bug` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `bug_id` varchar(100) NOT NULL COMMENT '缺陷Id',
  `parent_id` varchar(64) DEFAULT NULL COMMENT '父缺陷bug_id，NULL/空表示顶层',
  `bug_name` varchar(100) NOT NULL DEFAULT '' COMMENT '缺陷名称',
  `environment` varchar(100) DEFAULT NULL COMMENT '环境',
  `scene` varchar(1000) NOT NULL DEFAULT '' COMMENT 'bug现象',
  `replay_step` text COMMENT '复现步骤',
  `expect_result` text COMMENT '预期结果',
  `real_result` text COMMENT '实际结果',
  `proposer_name` varchar(100) DEFAULT '' COMMENT '提出的团队',
  `proposer` varchar(100) NOT NULL DEFAULT '' COMMENT '提出人',
  `acceptor_name` varchar(100) DEFAULT NULL COMMENT '接受团队',
  `acceptor` varchar(100) DEFAULT NULL COMMENT '接受人',
  `start_time` bigint DEFAULT NULL COMMENT '开始时间',
  `tags` varchar(255) DEFAULT NULL COMMENT '标签，英文逗号拼接',
  `level` int NOT NULL COMMENT 'bug严重级别',
  `expect_time` bigint DEFAULT NULL COMMENT '预计结束时间（毫秒时间戳），NULL表示未设置',
  `status` int NOT NULL DEFAULT '1' COMMENT 'bug状态',
  `relation_id` varchar(64) DEFAULT NULL COMMENT '需求ID',
  `create_time` bigint NOT NULL COMMENT '创建时间',
  `update_time` bigint DEFAULT NULL COMMENT '更新时间',
  `iteration_id` varchar(64) DEFAULT NULL COMMENT '迭代ID',
  `space_id` varchar(64) NOT NULL DEFAULT '' COMMENT '空间ID',
  `workload` int NOT NULL DEFAULT '0' COMMENT '开发人日',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_bug_id` (`bug_id`),
  KEY `idx_space_status_create` (`space_id`,`status`,`create_time`),
  KEY `idx_acceptor_status` (`acceptor`,`status`),
  KEY `idx_iteration_id` (`iteration_id`),
  KEY `idx_bug_parent_id` (`parent_id`),
  KEY `idx_bug_space_expect` (`space_id`,`expect_time`)
) ENGINE=InnoDB AUTO_INCREMENT=2133502913765261315 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Dumping data for table `bug`
--

LOCK TABLES `bug` WRITE;
/*!40000 ALTER TABLE `bug` DISABLE KEYS */;
/*!40000 ALTER TABLE `bug` ENABLE KEYS */;
UNLOCK TABLES;

--
-- Table structure for table `build_tool`
--

DROP TABLE IF EXISTS `build_tool`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `build_tool` (
  `id` bigint unsigned NOT NULL AUTO_INCREMENT,
  `tool_id` varchar(64) NOT NULL DEFAULT '',
  `name` varchar(50) NOT NULL DEFAULT '',
  `type` varchar(10) NOT NULL DEFAULT '',
  `install_path` varchar(100) NOT NULL DEFAULT '',
  `description` varchar(256) DEFAULT NULL,
  `create_time` bigint NOT NULL,
  `update_time` bigint DEFAULT NULL,
  `build_config` varchar(2000) DEFAULT NULL,
  PRIMARY KEY (`id`)
) ENGINE=InnoDB AUTO_INCREMENT=3 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Dumping data for table `build_tool`
--

LOCK TABLES `build_tool` WRITE;
/*!40000 ALTER TABLE `build_tool` DISABLE KEYS */;
/*!40000 ALTER TABLE `build_tool` ENABLE KEYS */;
UNLOCK TABLES;

--
-- Table structure for table `business_status`
--

DROP TABLE IF EXISTS `business_status`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `business_status` (
  `id` bigint unsigned NOT NULL AUTO_INCREMENT,
  `status_name` varchar(40) DEFAULT NULL COMMENT '状态名称',
  `type` varchar(50) DEFAULT NULL COMMENT '状态类型',
  `sort` int DEFAULT NULL COMMENT '排序',
  `status_value` int DEFAULT NULL COMMENT '状态值',
  `status_color` varchar(20) DEFAULT NULL COMMENT '状态颜色',
  `operate_type` int DEFAULT '1' COMMENT '状态类型： 1 可变更状态 2 状态不可变更',
  PRIMARY KEY (`id`)
) ENGINE=InnoDB AUTO_INCREMENT=35 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Dumping data for table `business_status`
--

LOCK TABLES `business_status` WRITE;
/*!40000 ALTER TABLE `business_status` DISABLE KEYS */;
INSERT INTO `business_status` VALUES (1,'待接受','DEMAND',1,1,'#909399',1),(2,'已接受','DEMAND',2,2,'#409EFF',1),(3,'研发中','DEMAND',3,3,'#22d3ee',1),(4,'待验收','DEMAND',4,4,'#E6A23C',1),(5,'已发布','DEMAND',5,5,'#67C23A',1),(6,'已拒绝','DEMAND',8,6,'#F56C6C',3),(7,'待接受','BUG',1,1,'#E4E7ED',1),(8,'处理中','BUG',2,2,'#409EFF',1),(9,'测试中','BUG',3,3,'#409EFF',1),(10,'测试驳回','BUG',4,4,'#E6A23C',1),(11,'测试通过','BUG',5,5,'#67C23A',1),(12,'已发布','BUG',6,6,'#67C23A',2),(13,'未开始','ITERATION',1,1,'#909399',1),(14,'进行中','ITERATION',2,2,'#409EFF',1),(15,'已取消','ITERATION',4,3,'#F56C6C',3),(16,'已完成','ITERATION',3,4,'#67C23A',2),(17,'个人定制','DEMAND_TAG',1,1,'#F56C6C',1),(18,'业务需求','DEMAND_TAG',2,2,'#67C23A',1),(19,'延期需求','DEMAND_TAG',3,3,'#E6A23C',1),(20,'待开始','WORK',1,1,NULL,1),(21,'开发中','WORK',2,2,NULL,1),(22,'已完成','WORK',3,3,NULL,2),(23,'暂停','WORK',4,4,NULL,1),(24,'客户体验','DEMAND_VALUE',1,1,NULL,1),(25,'功能优化','DEMAND_VALUE',2,2,NULL,1),(26,'功能修复','DEMAND_VALUE',3,3,NULL,1),(27,'性能','DEMAND_VALUE',4,4,NULL,1),(28,'产品稳定性','DEMAND_VALUE',5,5,NULL,1),(29,'线上问题','BUG_TAG',1,1,'#F56C6C',1),(30,'性能问题','BUG_TAG',2,2,'#E6A23C',1),(31,'兼容性','BUG_TAG',3,3,'#409EFF',1),(32,'安全','BUG_TAG',4,4,'#67C23A',1),(33,'验收未通过','DEMAND',6,7,'#E6A23C',1),(34,'已验收','DEMAND',7,8,'#67C23A',2);
/*!40000 ALTER TABLE `business_status` ENABLE KEYS */;
UNLOCK TABLES;

--
-- Table structure for table `case_global_context`
--

DROP TABLE IF EXISTS `case_global_context`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `case_global_context` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `union_id` varchar(64) NOT NULL COMMENT '测试集Id',
  `param_key` varchar(128) NOT NULL COMMENT '全局上下文参数Key',
  `param_value` varchar(1024) DEFAULT NULL COMMENT '全局上下文参数值',
  `create_time` bigint NOT NULL COMMENT '创建时间',
  `update_time` bigint DEFAULT NULL COMMENT '修改时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_case_global_param` (`union_id`,`param_key`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Dumping data for table `case_global_context`
--

LOCK TABLES `case_global_context` WRITE;
/*!40000 ALTER TABLE `case_global_context` DISABLE KEYS */;
/*!40000 ALTER TABLE `case_global_context` ENABLE KEYS */;
UNLOCK TABLES;

--
-- Table structure for table `code_change`
--

DROP TABLE IF EXISTS `code_change`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `code_change` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `change_id` varchar(64) NOT NULL COMMENT '变更Id',
  `change_name` varchar(50) DEFAULT NULL COMMENT '变更名称',
  `change_desc` varchar(500) DEFAULT NULL COMMENT '变更描述',
  `change_branch` varchar(500) NOT NULL COMMENT '变更分支',
  `relation_id` varchar(100) DEFAULT NULL COMMENT '关联ID 每次的变更触发可以与需求或者是bug或者是一个优化项关联，通过这个关联的ID就可以在后续的代码工作中串联起来 达到观察工作流的作用',
  `service_id` varchar(100) NOT NULL COMMENT '服务Id',
  `relation_type` int DEFAULT NULL COMMENT '关联类型(需求、缺陷、工作项)',
  `relation_name` varchar(100) DEFAULT NULL COMMENT '关联资源名称',
  `create_time` bigint NOT NULL COMMENT '创建时间',
  `update_time` bigint DEFAULT NULL COMMENT '修改时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_change_id` (`change_id`),
  UNIQUE KEY `uk_service_id_change_branch` (`service_id`,`change_branch`),
  KEY `idx_relation_id_type` (`relation_id`,`relation_type`)
) ENGINE=InnoDB AUTO_INCREMENT=2134185585458671619 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Dumping data for table `code_change`
--

LOCK TABLES `code_change` WRITE;
/*!40000 ALTER TABLE `code_change` DISABLE KEYS */;
/*!40000 ALTER TABLE `code_change` ENABLE KEYS */;
UNLOCK TABLES;

--
-- Table structure for table `comment`
--

DROP TABLE IF EXISTS `comment`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `comment` (
  `id` bigint unsigned NOT NULL AUTO_INCREMENT,
  `comment_id` varchar(64) DEFAULT NULL COMMENT '评论ID',
  `relative_id` varchar(64) DEFAULT NULL COMMENT '评论关联的ID',
  `comment` varchar(1000) DEFAULT NULL COMMENT '评论的内容',
  `user_id` varchar(64) DEFAULT NULL COMMENT '评论的用户ID',
  `user_name` varchar(40) DEFAULT NULL COMMENT '用户名称',
  `create_time` bigint NOT NULL COMMENT '创建时间',
  `update_time` bigint DEFAULT NULL COMMENT '修改时间',
  PRIMARY KEY (`id`),
  KEY `idx_relative_create` (`relative_id`,`create_time`)
) ENGINE=InnoDB AUTO_INCREMENT=2133501018841628674 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Dumping data for table `comment`
--

LOCK TABLES `comment` WRITE;
/*!40000 ALTER TABLE `comment` DISABLE KEYS */;
/*!40000 ALTER TABLE `comment` ENABLE KEYS */;
UNLOCK TABLES;

--
-- Table structure for table `demand`
--

DROP TABLE IF EXISTS `demand`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `demand` (
  `id` bigint unsigned NOT NULL AUTO_INCREMENT,
  `demand_id` varchar(64) NOT NULL COMMENT '需求Id',
  `parent_id` varchar(64) DEFAULT NULL COMMENT '父需求demand_id，NULL/空表示顶层',
  `demand_name` varchar(50) DEFAULT NULL COMMENT '需求名称',
  `demand_content` text COMMENT '需求内容',
  `customer_value` varchar(40) DEFAULT NULL COMMENT '客户价值',
  `proposer_name` varchar(64) NOT NULL DEFAULT '' COMMENT '需求提出人名称',
  `proposer` varchar(64) NOT NULL DEFAULT '' COMMENT '需求提出人ID',
  `acceptor_name` varchar(64) DEFAULT NULL COMMENT '需求接受人名称',
  `acceptor` varchar(64) DEFAULT NULL COMMENT '需求接受人ID',
  `accept_time` bigint DEFAULT NULL COMMENT '接受时间',
  `status` int NOT NULL COMMENT '需求状态',
  `level` int DEFAULT NULL COMMENT '需求级别',
  `expect_time` bigint NOT NULL COMMENT '期待完成时间',
  `start_time` bigint DEFAULT NULL COMMENT '需求开始时间',
  `workload` int DEFAULT '0' COMMENT '工作量(人日)',
  `tag` varchar(255) DEFAULT NULL COMMENT '需求标签，英文逗号拼接',
  `create_time` bigint NOT NULL COMMENT '创建时间',
  `update_time` bigint DEFAULT NULL COMMENT '修改时间',
  `iteration_id` varchar(64) DEFAULT NULL COMMENT '迭代ID',
  `space_id` varchar(64) DEFAULT NULL COMMENT '空间ID',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_demand_id` (`demand_id`),
  KEY `idx_space_status_create` (`space_id`,`status`,`create_time`),
  KEY `idx_iteration_id` (`iteration_id`),
  KEY `idx_proposer` (`proposer`),
  KEY `idx_demand_parent_id` (`parent_id`),
  KEY `idx_demand_space_expect` (`space_id`,`expect_time`)
) ENGINE=InnoDB AUTO_INCREMENT=2134289373670408194 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Dumping data for table `demand`
--

LOCK TABLES `demand` WRITE;
/*!40000 ALTER TABLE `demand` DISABLE KEYS */;
/*!40000 ALTER TABLE `demand` ENABLE KEYS */;
UNLOCK TABLES;

--
-- Table structure for table `dispatch_log`
--

DROP TABLE IF EXISTS `dispatch_log`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `dispatch_log` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `log_id` varchar(64) NOT NULL COMMENT '日志Id',
  `log_type` int NOT NULL COMMENT '任务类型 1 pipeline  2 feature',
  `source_id` varchar(320) NOT NULL DEFAULT '' COMMENT '任务日志触发源',
  `source_name` varchar(100) DEFAULT NULL COMMENT '触发源名称',
  `node_ip` varchar(100) DEFAULT NULL COMMENT '任务执行master节点Ip',
  `log_status` int NOT NULL DEFAULT '1' COMMENT '任务日志状态',
  `lock_version` int DEFAULT NULL COMMENT '乐观锁版本号',
  `source_record_id` varchar(100) DEFAULT NULL COMMENT '任务来源记录id',
  `create_time` bigint NOT NULL COMMENT '创建时间',
  `update_time` bigint NOT NULL COMMENT '更新时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_log_id` (`log_id`),
  KEY `idx_log_status_create_time` (`log_status`,`create_time`),
  KEY `idx_create_time` (`create_time`)
) ENGINE=InnoDB AUTO_INCREMENT=2136391361098526722 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Dumping data for table `dispatch_log`
--

LOCK TABLES `dispatch_log` WRITE;
/*!40000 ALTER TABLE `dispatch_log` DISABLE KEYS */;
/*!40000 ALTER TABLE `dispatch_log` ENABLE KEYS */;
UNLOCK TABLES;

--
-- Table structure for table `environment`
--

DROP TABLE IF EXISTS `environment`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `environment` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `env_id` varchar(64) NOT NULL COMMENT '环境Id',
  `env_name` varchar(50) NOT NULL COMMENT '环境名称',
  `env_code` varchar(64) NOT NULL COMMENT '环境编码',
  `env_category` int NOT NULL DEFAULT '1' COMMENT '环境类别 1 统一环境 2 项目环境',
  `env_level` int DEFAULT NULL COMMENT '环境级别 1 开发 2 测试 3 预发 4 生产 9 自定义',
  `env_type` int NOT NULL DEFAULT '2' COMMENT '部署类型 1 ssh 2 k8s',
  `env_status` int NOT NULL DEFAULT '2' COMMENT '环境状态 1 创建中 2 可用 3 停用 4 创建失败 5 已归档',
  `health_status` int NOT NULL DEFAULT '0' COMMENT '健康状态 0 未检测 1 正常 2 检测失败',
  `last_check_at` bigint DEFAULT NULL COMMENT '最近检测时间',
  `last_check_msg` varchar(500) DEFAULT NULL COMMENT '最近检测信息',
  `env_params` text COMMENT '环境连接参数',
  `registry_list` text COMMENT '注册中心列表',
  `baseline_env_id` varchar(64) DEFAULT NULL COMMENT '基线统一环境Id',
  `fallback_mode` int NOT NULL DEFAULT '0' COMMENT '兜底模式 0 未启用 1 K8S_SERVICE 2 REGISTRY_NAMESPACE',
  `expire_at` bigint DEFAULT NULL COMMENT '到期时间',
  `entry_url` varchar(500) DEFAULT NULL COMMENT '项目环境入口地址',
  `remark` varchar(500) DEFAULT NULL COMMENT '备注',
  `owner_id` varchar(64) DEFAULT NULL COMMENT '负责人Id',
  `creator_id` varchar(64) DEFAULT NULL COMMENT '创建人Id',
  `create_time` bigint NOT NULL COMMENT '创建时间',
  `update_time` bigint DEFAULT NULL COMMENT '更新时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_env_id` (`env_id`),
  UNIQUE KEY `uk_env_code` (`env_code`),
  KEY `idx_env_category_status` (`env_category`,`env_status`),
  KEY `idx_env_baseline` (`baseline_env_id`),
  KEY `idx_env_owner` (`owner_id`)
) ENGINE=InnoDB AUTO_INCREMENT=2134606999307276290 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Dumping data for table `environment`
--

LOCK TABLES `environment` WRITE;
/*!40000 ALTER TABLE `environment` DISABLE KEYS */;
INSERT INTO `environment` VALUES (2134606999307276289,'1d2f6a32872b42688dddb6f6cbd29b6b','docker环境','dev',1,1,1,2,1,1797849286933,'SSH 连接正常','{\"remotePath\":\"/opt/app\",\"sshIp\":\"127.0.0.1\",\"sshPort\":2222,\"user\":\"root\",\"password\":\"4Xy1mchhPeajS7y1mfaZVQkPJBMezt9imJzq7YKkCUm4BsQ=\"}','[]',NULL,0,NULL,NULL,NULL,'d595a3d55b4e47978dd25cb8acb3e753','d595a3d55b4e47978dd25cb8acb3e753',1797764942370,1797849286933);
/*!40000 ALTER TABLE `environment` ENABLE KEYS */;
UNLOCK TABLES;

--
-- Table structure for table `environment_app`
--

DROP TABLE IF EXISTS `environment_app`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `environment_app` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `env_id` varchar(64) NOT NULL COMMENT '环境Id',
  `service_id` varchar(64) NOT NULL COMMENT '服务Id',
  `service_name` varchar(100) DEFAULT NULL COMMENT '服务名称',
  `version` varchar(100) DEFAULT NULL COMMENT '已部署版本',
  `deploy_status` int NOT NULL DEFAULT '0' COMMENT '部署状态 0 未部署 1 部署中 2 部署成功 3 部署失败',
  `deploy_time` bigint DEFAULT NULL COMMENT '最近部署时间',
  `local_instance_count` int DEFAULT '0' COMMENT '环境内实例数',
  `fallback_instance_count` int DEFAULT '0' COMMENT '兜底实例数',
  `message` varchar(500) DEFAULT NULL COMMENT '兜底视图同步信息',
  `create_time` bigint NOT NULL COMMENT '创建时间',
  `update_time` bigint DEFAULT NULL COMMENT '更新时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_env_service` (`env_id`,`service_id`)
) ENGINE=InnoDB AUTO_INCREMENT=2135320017233518595 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Dumping data for table `environment_app`
--

LOCK TABLES `environment_app` WRITE;
/*!40000 ALTER TABLE `environment_app` DISABLE KEYS */;
INSERT INTO `environment_app` VALUES (2135320017233518594,'1d2f6a32872b42688dddb6f6cbd29b6b','db1734070f864206821a8b0ce3b6ccfe','windy-demo',NULL,2,1798090870519,1,0,'部署成功',1797934939092,1798090870584);
/*!40000 ALTER TABLE `environment_app` ENABLE KEYS */;
UNLOCK TABLES;

--
-- Table structure for table `environment_deploy_record`
--

DROP TABLE IF EXISTS `environment_deploy_record`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `environment_deploy_record` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `record_id` varchar(64) NOT NULL COMMENT '部署记录Id',
  `env_id` varchar(64) NOT NULL COMMENT '环境Id',
  `service_id` varchar(64) NOT NULL COMMENT '服务Id',
  `service_name` varchar(100) DEFAULT NULL COMMENT '服务名称',
  `version` varchar(100) DEFAULT NULL COMMENT '版本',
  `port` int DEFAULT NULL COMMENT '分配的端口',
  `status` int NOT NULL DEFAULT '0' COMMENT '部署状态 0 部署中 1 部署成功 2 部署失败',
  `message` varchar(500) DEFAULT NULL COMMENT '部署信息',
  `deploy_time` bigint DEFAULT NULL COMMENT '部署时间',
  `create_time` bigint NOT NULL COMMENT '创建时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_record_id` (`record_id`),
  KEY `idx_env_deploy_env` (`env_id`)
) ENGINE=InnoDB AUTO_INCREMENT=2135974041255510018 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Dumping data for table `environment_deploy_record`
--

LOCK TABLES `environment_deploy_record` WRITE;
/*!40000 ALTER TABLE `environment_deploy_record` DISABLE KEYS */;
INSERT INTO `environment_deploy_record` VALUES (2135320017191575554,'e782942f109142a0a1e5140d94ffda11','1d2f6a32872b42688dddb6f6cbd29b6b','db1734070f864206821a8b0ce3b6ccfe','windy-demo',NULL,NULL,2,'bleFuture.java:1700); com.zj.common.concurrent.WindyThreadPool$TrackedRunnable.run(WindyThreadPool.java:227); com.zj.common.digest.DigestExecutors.lambda$wrap$0(DigestExecutors.java:25); com.zj.common.concurrent.WrapperRunnable.lambda$wrapper$1(WrapperRunnable.java:45); java.base/java.util.concurrent.ThreadPoolExecutor.runWorker(ThreadPoolExecutor.java:1128); java.base/java.util.concurrent.ThreadPoolExecutor$Worker.run(ThreadPoolExecutor.java:628); java.base/java.lang.Thread.run(Thread.java:829)',1797934939047,1797934939074),(2135621451124686850,'0b9bbe01e5984f7ea387935b8313a264','1d2f6a32872b42688dddb6f6cbd29b6b','db1734070f864206821a8b0ce3b6ccfe','windy-demo',NULL,NULL,1,'部署成功',1798006806504,1798006806525),(2135974041255510017,'c1285fa425ce4bad8d62a78aad8eb4b8','1d2f6a32872b42688dddb6f6cbd29b6b','db1734070f864206821a8b0ce3b6ccfe','windy-demo',NULL,NULL,1,'部署成功',1798090870519,1798090870557);
/*!40000 ALTER TABLE `environment_deploy_record` ENABLE KEYS */;
UNLOCK TABLES;

--
-- Table structure for table `environment_member`
--

DROP TABLE IF EXISTS `environment_member`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `environment_member` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `env_id` varchar(64) NOT NULL COMMENT '环境Id',
  `user_id` varchar(64) NOT NULL COMMENT '成员用户Id',
  `role` varchar(16) NOT NULL DEFAULT 'MEMBER' COMMENT '成员角色 OWNER/MEMBER',
  `create_time` bigint NOT NULL COMMENT '创建时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_env_user` (`env_id`,`user_id`),
  KEY `idx_env_member_user` (`user_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Dumping data for table `environment_member`
--

LOCK TABLES `environment_member` WRITE;
/*!40000 ALTER TABLE `environment_member` DISABLE KEYS */;
/*!40000 ALTER TABLE `environment_member` ENABLE KEYS */;
UNLOCK TABLES;

--
-- Table structure for table `environment_port`
--

DROP TABLE IF EXISTS `environment_port`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `environment_port` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `env_id` varchar(64) NOT NULL COMMENT '环境Id',
  `service_id` varchar(64) NOT NULL COMMENT '服务Id',
  `port` int NOT NULL COMMENT '分配端口',
  `create_time` bigint NOT NULL COMMENT '创建时间',
  `update_time` bigint DEFAULT NULL COMMENT '更新时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_env_port_service` (`env_id`,`service_id`),
  UNIQUE KEY `uk_env_port` (`env_id`,`port`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Dumping data for table `environment_port`
--

LOCK TABLES `environment_port` WRITE;
/*!40000 ALTER TABLE `environment_port` DISABLE KEYS */;
/*!40000 ALTER TABLE `environment_port` ENABLE KEYS */;
UNLOCK TABLES;

--
-- Table structure for table `environment_renew_log`
--

DROP TABLE IF EXISTS `environment_renew_log`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `environment_renew_log` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `env_id` varchar(64) NOT NULL COMMENT '环境Id',
  `old_expire_at` bigint DEFAULT NULL COMMENT '原到期时间',
  `new_expire_at` bigint DEFAULT NULL COMMENT '新到期时间',
  `reason` varchar(200) NOT NULL COMMENT '续期原因',
  `operator_id` varchar(64) DEFAULT NULL COMMENT '操作人Id',
  `operator_name` varchar(100) DEFAULT NULL COMMENT '操作人名称',
  `create_time` bigint NOT NULL COMMENT '创建时间',
  PRIMARY KEY (`id`),
  KEY `idx_env_renew_env` (`env_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Dumping data for table `environment_renew_log`
--

LOCK TABLES `environment_renew_log` WRITE;
/*!40000 ALTER TABLE `environment_renew_log` DISABLE KEYS */;
/*!40000 ALTER TABLE `environment_renew_log` ENABLE KEYS */;
UNLOCK TABLES;

--
-- Table structure for table `environment_variable`
--

DROP TABLE IF EXISTS `environment_variable`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `environment_variable` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `variable_id` varchar(64) NOT NULL COMMENT '变量Id',
  `env_id` varchar(64) NOT NULL COMMENT '环境Id',
  `var_key` varchar(100) NOT NULL COMMENT '变量名',
  `var_value` text COMMENT '变量值',
  `is_secret` int NOT NULL DEFAULT '0' COMMENT '是否敏感 0 否 1 是',
  `description` varchar(200) DEFAULT NULL COMMENT '变量描述',
  `create_time` bigint NOT NULL COMMENT '创建时间',
  `update_time` bigint DEFAULT NULL COMMENT '更新时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_variable_id` (`variable_id`),
  UNIQUE KEY `uk_env_var_key` (`env_id`,`var_key`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Dumping data for table `environment_variable`
--

LOCK TABLES `environment_variable` WRITE;
/*!40000 ALTER TABLE `environment_variable` DISABLE KEYS */;
/*!40000 ALTER TABLE `environment_variable` ENABLE KEYS */;
UNLOCK TABLES;

--
-- Table structure for table `execute_point`
--

DROP TABLE IF EXISTS `execute_point`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `execute_point` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `point_id` varchar(64) NOT NULL COMMENT '用例Id',
  `execute_type` int DEFAULT '1' COMMENT '执行类型',
  `feature_id` varchar(64) NOT NULL COMMENT '用例Id',
  `description` varchar(200) DEFAULT NULL COMMENT '执行点描述',
  `feature_info` text NOT NULL COMMENT '特性运行信息',
  `compare_define` text COMMENT '特性执行结果比较',
  `variables` varchar(1000) DEFAULT NULL COMMENT '执行响应结果参数',
  `test_stage` int NOT NULL COMMENT '用例阶段',
  `sort_order` int DEFAULT NULL COMMENT '排序',
  `template_id` varchar(64) DEFAULT NULL COMMENT '模版Id',
  `create_time` bigint NOT NULL COMMENT '创建时间',
  `update_time` bigint DEFAULT NULL COMMENT '更新时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_point_id` (`point_id`),
  KEY `idx_feature_id` (`feature_id`),
  KEY `idx_template_id` (`template_id`)
) ENGINE=InnoDB AUTO_INCREMENT=2134627447629799426 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Dumping data for table `execute_point`
--

LOCK TABLES `execute_point` WRITE;
/*!40000 ALTER TABLE `execute_point` DISABLE KEYS */;
INSERT INTO `execute_point` VALUES (2134625104360235009,'fd7523f370224194a457912c5bcf2be8',1,'087b37a3c340477680fcd3c9fbcaaf2c','hello','{\"name\":\"hello\",\"service\":\"${host}/hello\",\"invokeType\":2,\"description\":\"hello\",\"method\":\"GET\",\"headers\":{},\"params\":[{\"paramKey\":\"host\",\"type\":\"String\",\"description\":\"request domain address\",\"value\":\"${host}\",\"position\":\"Path\",\"initData\":{\"data\":\"${host}\"}}]}','[{\"compareKey\":\"$body.code\",\"operator\":\"equal\",\"expectValue\":\"200\"}]',NULL,2,0,'5754e1d890a040e59643946d60527fbd',1797769258953,1797769761586),(2134627447629799425,'04deef6c3bb1451c93d23813cb0f3f33',1,'17961d0fd2344551b90e33d84d5a729f','message','{\"name\":\"message\",\"service\":\"${host}/message\",\"invokeType\":2,\"description\":\"message\",\"method\":\"POST\",\"headers\":{},\"params\":[{\"paramKey\":\"name\",\"type\":\"String\",\"value\":\"古月澜\",\"position\":\"Body\",\"initData\":{}},{\"paramKey\":\"host\",\"type\":\"String\",\"description\":\"request domain address\",\"value\":\"${host}\",\"position\":\"Path\",\"initData\":{\"data\":\"${host}\"}}]}','[{\"compareKey\":\"$body.code\",\"operator\":\"equal\",\"expectValue\":\"200\"}]',NULL,2,0,'f6bb660e60404f8691715c56d2c5d483',1797769817632,1797769817632);
/*!40000 ALTER TABLE `execute_point` ENABLE KEYS */;
UNLOCK TABLES;

--
-- Table structure for table `execute_record`
--

DROP TABLE IF EXISTS `execute_record`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `execute_record` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `execute_record_id` varchar(64) NOT NULL COMMENT '执行点记录',
  `history_id` varchar(64) NOT NULL COMMENT '历史记录ID',
  `status` int NOT NULL DEFAULT '1' COMMENT '执行点运行状态',
  `execute_result` text COMMENT '执行结果',
  `execute_point_name` varchar(100) DEFAULT NULL COMMENT '执行点名称',
  `execute_point_id` varchar(64) DEFAULT NULL COMMENT '执行点ID',
  `execute_type` int DEFAULT NULL COMMENT '执行类型',
  `test_stage` int DEFAULT NULL COMMENT '测试阶段',
  `create_time` bigint NOT NULL COMMENT '创建时间',
  `update_time` bigint DEFAULT NULL COMMENT '修改时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_execute_record_id` (`execute_record_id`),
  KEY `idx_history_id` (`history_id`)
) ENGINE=InnoDB AUTO_INCREMENT=2136391361740255234 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Dumping data for table `execute_record`
--

LOCK TABLES `execute_record` WRITE;
/*!40000 ALTER TABLE `execute_record` DISABLE KEYS */;
/*!40000 ALTER TABLE `execute_record` ENABLE KEYS */;
UNLOCK TABLES;

--
-- Table structure for table `execute_template`
--

DROP TABLE IF EXISTS `execute_template`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `execute_template` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `template_id` varchar(64) NOT NULL COMMENT '特性id',
  `template_type` int DEFAULT '1' COMMENT '模版类型',
  `service` varchar(500) DEFAULT NULL COMMENT '特性执行类名',
  `method` varchar(100) DEFAULT NULL COMMENT '特性执行方法名',
  `name` varchar(100) DEFAULT NULL COMMENT '特性执行名称',
  `owner` varchar(64) DEFAULT NULL COMMENT '模版拥有者',
  `description` varchar(100) DEFAULT NULL COMMENT '特性描述',
  `source` varchar(100) DEFAULT NULL COMMENT '特性原路径',
  `param` text COMMENT '模版参数',
  `invoke_type` int DEFAULT NULL COMMENT '执行调用方式 1 本地方法  2 Http',
  `header` text COMMENT 'invoke_type为http时，请求Header',
  `related_id` varchar(64) DEFAULT NULL COMMENT '关联的模版的Id',
  `create_time` bigint NOT NULL COMMENT '创建时间',
  `update_time` bigint DEFAULT NULL COMMENT '更新时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_template_id` (`template_id`)
) ENGINE=InnoDB AUTO_INCREMENT=2134176235113541635 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Dumping data for table `execute_template`
--

LOCK TABLES `execute_template` WRITE;
/*!40000 ALTER TABLE `execute_template` DISABLE KEYS */;
INSERT INTO `execute_template` VALUES (1,'71a26960299f49c3aa26b687ea2fbdb2',2,NULL,'','for循环','','循环查询',NULL,NULL,NULL,NULL,NULL,1670927202853,1670927202853),(2,'71a26960299f49c3aa26b687ea2fbdb3',3,NULL,'','if判断','','条件执行',NULL,NULL,NULL,NULL,NULL,1670927202853,1670927202853),(3,'71a26960299f49c3aa26b687ea2fbdba',4,'com.zj.client.handler.feature.ability.mysql.MysqlFeature','executeQuery','mysql查询','','执行mysql语句',NULL,'[{\"defaultValue\":{\"defaultValue\":\"\"},\"description\":\"mysql连接地址\",\"paramKey\":\"connect\",\"type\":\"String\"},{\"defaultValue\":{\"defaultValue\":\"\"},\"description\":\"数据库名称\",\"paramKey\":\"dbName\",\"type\":\"String\"},{\"defaultValue\":{\"defaultValue\":\"\"},\"description\":\"数据库用户\",\"paramKey\":\"user\",\"type\":\"String\"},{\"defaultValue\":{\"defaultValue\":\"\"},\"description\":\"用户密码\",\"paramKey\":\"password\",\"type\":\"String\"},{\"defaultValue\":{\"defaultValue\":\"\"},\"description\":\"执行的sql\",\"paramKey\":\"sql\",\"type\":\"String\"}]',1,'{}',NULL,1670927202853,1692542168926),(4,'f18a546c54fe4f70bae3a0b529e46908',4,'com.zj.client.handler.feature.ability.http.HttpFeature','startHttp','Http请求','','简单的http请求',NULL,'[{\"defaultValue\":{\"defaultValue\":\"\"},\"description\":\"请求的url\",\"paramKey\":\"url\",\"type\":\"String\"},{\"defaultValue\":{\"defaultValue\":\"\",\"range\":[\"GET\",\"POST\",\"PUT\",\"DELETE\"]},\"description\":\"请求的Http方法\",\"paramKey\":\"method\",\"type\":\"Array\"},{\"defaultValue\":{\"defaultValue\":\"\"},\"description\":\"http请求的header\",\"paramKey\":\"headers\",\"type\":\"Map\"},{\"defaultValue\":{\"defaultValue\":\"\"},\"description\":\"请求的body内容\",\"paramKey\":\"body\",\"type\":\"String\"}]',1,NULL,NULL,1671003944283,1675230014305),(5,'9dcb1e34d902487fa2e5698a14dbb552',4,'com.zj.client.handler.feature.ability.kafka.KafkaFeature','startConsume','kafka消费','','消费kafka消息',NULL,'[{\"description\":\"kafka地址ip:port格式\",\"paramKey\":\"address\",\"type\":\"String\"},{\"description\":\"kafka消费topic\",\"paramKey\":\"topic\",\"type\":\"String\"},{\"description\":\"kafka消费群组\",\"paramKey\":\"group\",\"type\":\"String\"}]',1,NULL,NULL,1673421517596,1673421517596),(6,'ef4fa4c63cc8488c801590eca36580d4',4,'com.zj.client.handler.feature.ability.kafka.KafkaFeature','produceMessage','发送Kafak消息','','发送kafka消息',NULL,'[{\"description\":\"发送的topic\",\"paramKey\":\"topic\",\"type\":\"String\"},{\"description\":\"发送消息的key\",\"paramKey\":\"key\",\"type\":\"String\"},{\"description\":\"发送kafka消息内容\",\"paramKey\":\"value\",\"type\":\"String\"},{\"description\":\"发送超时时间，单位秒\",\"paramKey\":\"timeout\",\"type\":\"Integer\"},{\"description\":\"kafka地址格式ip:port\",\"paramKey\":\"address\",\"type\":\"String\"}]',1,NULL,NULL,1673422627042,1673423118348),(7,'d9329caeea7340f4bec38d5727e521c8',4,'com.zj.client.handler.feature.ability.redis.RedisFeature','setValue','Redis设置Value','','设置redis值',NULL,'[{\"description\":\"redis实例IP\",\"paramKey\":\"ip\",\"type\":\"String\"},{\"description\":\"redis实例端口\",\"paramKey\":\"port\",\"type\":\"Integer\"},{\"description\":\"设置Key\",\"paramKey\":\"key\",\"type\":\"String\"},{\"description\":\"设置value\",\"paramKey\":\"value\",\"type\":\"String\"},{\"description\":\"超时时间\",\"paramKey\":\"timeout\",\"type\":\"Integer\"}]',1,NULL,NULL,1673431790811,1673431790811),(8,'a145661e75e040d0bb7be75fedf6c60e',4,'com.zj.client.handler.feature.ability.redis.RedisFeature','getValue','获取Redis值','','获取redis值',NULL,'[{\"description\":\"redis实例ip\",\"paramKey\":\"ip\",\"type\":\"String\"},{\"description\":\"redis实例端口\",\"paramKey\":\"port\",\"type\":\"Integer\"},{\"description\":\"key\",\"paramKey\":\"key\",\"type\":\"String\"}]',1,NULL,NULL,1673431883618,1673431883618),(9,'a145661e75e040d0bb7be75fed678tyh',4,'com.zj.client.handler.feature.ability.wait.WaitInvoker','waitTimeout','等待执行','','等待执行',NULL,'[{\"description\":\"等待时间，单位秒\",\"paramKey\":\"timeout\",\"type\":\"Long\"}]',1,NULL,NULL,1673431883618,1673431883618),(10,'71a26960299f49c3aa26b687ea226626',6,NULL,'','js代码段','','自定义动态参数',NULL,NULL,NULL,NULL,NULL,1670927202853,1670927202853),(11,'71a26960299f49c3aa26b687ea2fbdyy',7,NULL,'','异步线程','','异步执行',NULL,NULL,NULL,NULL,NULL,1670927202853,1670927202853),(1926166724202328065,'81c6894170554959800ae5a9e69015f8',1,'${host}/hello','GET','hello接口','d738e2841bc041a38cab9d3179dd0434','hello接口',NULL,'[{\"description\":\"request domain address\",\"initData\":{\"data\":\"${host}\"},\"paramKey\":\"host\",\"position\":\"Path\",\"type\":\"String\"}]',2,'{}',NULL,1748068908137,1748068908137),(1926166724202328066,'1488e0c2186545f49350b2b93ee3f493',1,'${host}/message','POST','message接口','d738e2841bc041a38cab9d3179dd0434','message测试接口',NULL,'[{\"description\":\"用户名称\",\"initData\":{},\"paramKey\":\"name\",\"position\":\"Body\",\"type\":\"String\"},{\"description\":\"request domain address\",\"initData\":{\"data\":\"${host}\"},\"paramKey\":\"host\",\"position\":\"Path\",\"type\":\"String\"}]',2,'{}',NULL,1748068908138,1748068908138),(2134176235113541633,'5754e1d890a040e59643946d60527fbd',1,'${host}/hello','GET','hello','db1734070f864206821a8b0ce3b6ccfe','hello',NULL,'[{\"paramKey\":\"host\",\"type\":\"String\",\"description\":\"request domain address\",\"position\":\"Path\",\"initData\":{\"data\":\"${host}\"}}]',2,'{}',NULL,1797662240182,1797662240182),(2134176235113541634,'f6bb660e60404f8691715c56d2c5d483',1,'${host}/message','POST','message','db1734070f864206821a8b0ce3b6ccfe','message',NULL,'[{\"paramKey\":\"name\",\"type\":\"String\",\"position\":\"Body\",\"initData\":{}},{\"paramKey\":\"host\",\"type\":\"String\",\"description\":\"request domain address\",\"position\":\"Path\",\"initData\":{\"data\":\"${host}\"}}]',2,'{}',NULL,1797662240182,1797662240182);
/*!40000 ALTER TABLE `execute_template` ENABLE KEYS */;
UNLOCK TABLES;

--
-- Table structure for table `feature_history`
--

DROP TABLE IF EXISTS `feature_history`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `feature_history` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `history_id` varchar(100) NOT NULL COMMENT '历史Id',
  `feature_id` varchar(64) NOT NULL DEFAULT '' COMMENT '用例ID',
  `feature_name` varchar(100) DEFAULT NULL COMMENT '用例名称',
  `record_id` varchar(100) DEFAULT NULL COMMENT '执行记录Id',
  `execute_status` int DEFAULT NULL COMMENT '执行状态',
  `create_time` bigint NOT NULL COMMENT '创建时间',
  `update_time` bigint DEFAULT NULL COMMENT '修改时间',
  PRIMARY KEY (`id`),
  KEY `idx_record_id` (`record_id`),
  KEY `idx_history_id` (`history_id`),
  KEY `idx_feature_id` (`feature_id`),
  KEY `idx_create_time` (`create_time`)
) ENGINE=InnoDB AUTO_INCREMENT=2136391361702506498 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Dumping data for table `feature_history`
--

LOCK TABLES `feature_history` WRITE;
/*!40000 ALTER TABLE `feature_history` DISABLE KEYS */;
/*!40000 ALTER TABLE `feature_history` ENABLE KEYS */;
UNLOCK TABLES;

--
-- Table structure for table `feature_info`
--

DROP TABLE IF EXISTS `feature_info`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `feature_info` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `test_case_id` varchar(100) NOT NULL DEFAULT '' COMMENT '测试用例集ID',
  `feature_id` varchar(100) NOT NULL DEFAULT '' COMMENT '用例Id',
  `feature_name` varchar(100) DEFAULT NULL COMMENT '用例名称',
  `parent_id` varchar(100) DEFAULT NULL COMMENT '父节点Id',
  `feature_type` int NOT NULL DEFAULT '1' COMMENT '用例类型',
  `status` int NOT NULL DEFAULT '1' COMMENT '用例状态',
  `create_time` bigint NOT NULL COMMENT '创建时间',
  `update_time` bigint DEFAULT NULL COMMENT '更新时间',
  `sort_order` int DEFAULT '1' COMMENT '排序',
  `description` varchar(256) DEFAULT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_feature_id` (`feature_id`),
  KEY `idx_test_case_id` (`test_case_id`)
) ENGINE=InnoDB AUTO_INCREMENT=2134624966036283394 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Dumping data for table `feature_info`
--

LOCK TABLES `feature_info` WRITE;
/*!40000 ALTER TABLE `feature_info` DISABLE KEYS */;
INSERT INTO `feature_info` VALUES (2134624850466430978,'c7a057031c1d493e9c4a0cb8a331e456','087b37a3c340477680fcd3c9fbcaaf2c','hello',NULL,1,1,1797769198420,1797769761581,1,NULL),(2134624966036283393,'c7a057031c1d493e9c4a0cb8a331e456','17961d0fd2344551b90e33d84d5a729f','message',NULL,1,1,1797769225974,1797769817630,1,NULL);
/*!40000 ALTER TABLE `feature_info` ENABLE KEYS */;
UNLOCK TABLES;

--
-- Table structure for table `feature_tag`
--

DROP TABLE IF EXISTS `feature_tag`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `feature_tag` (
  `feature_id` varchar(64) NOT NULL COMMENT '用例Id',
  `tag_value` varchar(100) NOT NULL COMMENT '标签值',
  `create_time` bigint NOT NULL COMMENT '创建时间',
  PRIMARY KEY (`feature_id`,`tag_value`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Dumping data for table `feature_tag`
--

LOCK TABLES `feature_tag` WRITE;
/*!40000 ALTER TABLE `feature_tag` DISABLE KEYS */;
/*!40000 ALTER TABLE `feature_tag` ENABLE KEYS */;
UNLOCK TABLES;

--
-- Table structure for table `generate_record`
--

DROP TABLE IF EXISTS `generate_record`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `generate_record` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `record_id` varchar(64) NOT NULL COMMENT '记录Id',
  `service_id` varchar(64) NOT NULL DEFAULT '' COMMENT '服务Id',
  `execute_params` varchar(256) DEFAULT NULL COMMENT '执行参数',
  `result` text COMMENT '执行记录',
  `status` int NOT NULL DEFAULT '1' COMMENT '执行状态',
  `version` varchar(50) NOT NULL COMMENT '二方包版本',
  `description` varchar(255) DEFAULT NULL COMMENT '版本描述',
  `create_time` bigint NOT NULL COMMENT '创建时间',
  `update_time` bigint DEFAULT NULL COMMENT '修改时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_service_id_version` (`service_id`,`version`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Dumping data for table `generate_record`
--

LOCK TABLES `generate_record` WRITE;
/*!40000 ALTER TABLE `generate_record` DISABLE KEYS */;
/*!40000 ALTER TABLE `generate_record` ENABLE KEYS */;
UNLOCK TABLES;

--
-- Table structure for table `iteration`
--

DROP TABLE IF EXISTS `iteration`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `iteration` (
  `id` bigint unsigned NOT NULL AUTO_INCREMENT,
  `iteration_id` varchar(64) NOT NULL DEFAULT '' COMMENT '迭代ID',
  `name` varchar(50) NOT NULL DEFAULT '' COMMENT '迭代名称',
  `description` varchar(256) DEFAULT NULL COMMENT '迭代描述',
  `start_time` bigint NOT NULL COMMENT '迭代开始时间',
  `end_time` bigint NOT NULL COMMENT '迭代结束时间',
  `status` int NOT NULL DEFAULT '1' COMMENT '迭代状态',
  `create_time` bigint NOT NULL COMMENT '创建时间',
  `update_time` bigint DEFAULT NULL COMMENT '修改时间',
  `user_id` varchar(64) NOT NULL DEFAULT '' COMMENT '迭代创建人ID',
  `space_id` varchar(64) NOT NULL DEFAULT '' COMMENT '空间ID',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_iteration_id` (`iteration_id`),
  KEY `idx_space_status` (`space_id`,`status`)
) ENGINE=InnoDB AUTO_INCREMENT=2133478128494682114 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Dumping data for table `iteration`
--

LOCK TABLES `iteration` WRITE;
/*!40000 ALTER TABLE `iteration` DISABLE KEYS */;
INSERT INTO `iteration` VALUES (2133478128494682113,'ffe59530186e411186a66572c5ef44bd','2432432','4324324324而惹我惹我惹',1797436800000,1801065600000,2,1797495798594,1797502242180,'e834c948b5474666aac1d9aa12cb3a5a','bd9c802452db44a3842777d36991a1e5');
/*!40000 ALTER TABLE `iteration` ENABLE KEYS */;
UNLOCK TABLES;

--
-- Table structure for table `metric_alert_rule`
--

DROP TABLE IF EXISTS `metric_alert_rule`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `metric_alert_rule` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `rule_id` varchar(64) DEFAULT NULL COMMENT '规则ID',
  `metric_id` varchar(64) DEFAULT NULL COMMENT '关联指标ID',
  `trigger_condition` varchar(100) DEFAULT NULL COMMENT '触发条件',
  `notify_channel` int DEFAULT NULL COMMENT '通知方式',
  `notify_template` varchar(200) DEFAULT NULL COMMENT '通知模版方式',
  `create_time` bigint NOT NULL COMMENT '创建时间',
  `update_time` bigint DEFAULT NULL COMMENT '修改时间',
  PRIMARY KEY (`id`),
  KEY `idx_metric_id` (`metric_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Dumping data for table `metric_alert_rule`
--

LOCK TABLES `metric_alert_rule` WRITE;
/*!40000 ALTER TABLE `metric_alert_rule` DISABLE KEYS */;
/*!40000 ALTER TABLE `metric_alert_rule` ENABLE KEYS */;
UNLOCK TABLES;

--
-- Table structure for table `metric_definition`
--

DROP TABLE IF EXISTS `metric_definition`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `metric_definition` (
  `id` int unsigned NOT NULL AUTO_INCREMENT,
  `metric_id` varchar(64) NOT NULL COMMENT '指标ID',
  `metric_name` varchar(100) DEFAULT NULL COMMENT '指标名称',
  `category` varchar(50) DEFAULT NULL COMMENT '指标分类',
  `calc_type` varchar(100) DEFAULT NULL COMMENT '计算方式',
  `create_time` bigint NOT NULL COMMENT '创建时间',
  `update_time` bigint DEFAULT NULL COMMENT '修改时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_metric_id` (`metric_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Dumping data for table `metric_definition`
--

LOCK TABLES `metric_definition` WRITE;
/*!40000 ALTER TABLE `metric_definition` DISABLE KEYS */;
/*!40000 ALTER TABLE `metric_definition` ENABLE KEYS */;
UNLOCK TABLES;

--
-- Table structure for table `metric_result`
--

DROP TABLE IF EXISTS `metric_result`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `metric_result` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `metric_id` varchar(64) NOT NULL COMMENT '指标ID',
  `metric_value` decimal(18,4) DEFAULT NULL COMMENT '统计值',
  `dimension` int DEFAULT NULL COMMENT '统计维度: 1个人 2团队',
  `related_id` varchar(64) DEFAULT NULL COMMENT '关联ID：用户ID或者团队ID',
  `tag` varchar(40) DEFAULT NULL COMMENT '标签计算结果的类型区分',
  `result_name` varchar(50) DEFAULT NULL COMMENT '计算结果的名称，用于表示计算的结果类型',
  `result_type` varchar(30) DEFAULT NULL,
  `create_time` bigint NOT NULL COMMENT '统计时间点',
  PRIMARY KEY (`id`),
  KEY `idx_tag_result_create` (`tag`,`result_name`,`create_time`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Dumping data for table `metric_result`
--

LOCK TABLES `metric_result` WRITE;
/*!40000 ALTER TABLE `metric_result` DISABLE KEYS */;
/*!40000 ALTER TABLE `metric_result` ENABLE KEYS */;
UNLOCK TABLES;

--
-- Table structure for table `metric_source_data`
--

DROP TABLE IF EXISTS `metric_source_data`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `metric_source_data` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `source_system` varchar(50) DEFAULT NULL COMMENT '数据来源系统',
  `data_type` varchar(50) DEFAULT NULL COMMENT '数据类型（需求/代码/缺陷）',
  `raw_json` text COMMENT '原始数据（完整Payload）',
  `create_time` bigint NOT NULL COMMENT '创建时间',
  PRIMARY KEY (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Dumping data for table `metric_source_data`
--

LOCK TABLES `metric_source_data` WRITE;
/*!40000 ALTER TABLE `metric_source_data` DISABLE KEYS */;
/*!40000 ALTER TABLE `metric_source_data` ENABLE KEYS */;
UNLOCK TABLES;

--
-- Table structure for table `microservice`
--

DROP TABLE IF EXISTS `microservice`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `microservice` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `service_id` varchar(64) NOT NULL COMMENT '服务Id',
  `git_url` varchar(1000) DEFAULT NULL COMMENT '服务git地址',
  `service_name` varchar(100) NOT NULL COMMENT '服务名称',
  `description` varchar(300) NOT NULL COMMENT '服务描述',
  `priority` int DEFAULT NULL COMMENT '服务优先级',
  `create_time` bigint NOT NULL COMMENT '创建时间',
  `update_time` bigint DEFAULT NULL COMMENT '修改时间',
  `config` text COMMENT '服务配置(包含服务的上下文、git配置、k8s配置等)',
  `api_coverage` int DEFAULT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_service_name` (`service_name`),
  UNIQUE KEY `uk_service_id` (`service_id`)
) ENGINE=InnoDB AUTO_INCREMENT=2133555373456228354 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Dumping data for table `microservice`
--

LOCK TABLES `microservice` WRITE;
/*!40000 ALTER TABLE `microservice` DISABLE KEYS */;
INSERT INTO `microservice` VALUES (2133555373456228353,'db1734070f864206821a8b0ce3b6ccfe','https://github.com/languyue/windy-demo.git','windy-demo','测试',1,1797514215230,1798128000068,'{\"gitAccessInfo\":{\"gitServiceName\":\"\"},\"serviceContext\":{\"deployType\":1,\"code\":\"Java\",\"buildVersion\":\"/Users/guyuelan/soft/maven\",\"mainBranch\":\"main\",\"servicePort\":8888},\"envParams\":[{\"related\":false}],\"volumes\":[{}],\"ports\":[{}],\"nodeStrategy\":{\"type\":\"\",\"value\":\"\"},\"appName\":\"windy-demo\",\"replicas\":1,\"strategy\":{\"type\":\"\"}}',100);
/*!40000 ALTER TABLE `microservice` ENABLE KEYS */;
UNLOCK TABLES;

--
-- Table structure for table `node_bind`
--

DROP TABLE IF EXISTS `node_bind`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `node_bind` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `node_id` varchar(100) NOT NULL COMMENT '执行点ID',
  `node_name` varchar(100) NOT NULL COMMENT '配置名称',
  `user_id` varchar(100) DEFAULT NULL COMMENT '创建人',
  `description` varchar(256) DEFAULT NULL COMMENT '描述',
  `create_time` bigint NOT NULL COMMENT '创建时间',
  `update_time` bigint DEFAULT NULL COMMENT '修改时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_node_id` (`node_id`)
) ENGINE=InnoDB AUTO_INCREMENT=10 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Dumping data for table `node_bind`
--

LOCK TABLES `node_bind` WRITE;
/*!40000 ALTER TABLE `node_bind` DISABLE KEYS */;
INSERT INTO `node_bind` VALUES (1,'07db7de5f7df4b7fa570ef9b14af24e9','代码构建','d595a3d55b4e47978dd25cb8acb3e753','代码构建',1692540580625,1797690032647),(2,'a13bf21127284a348ae151e78bbecc0c','执行等待','d595a3d55b4e47978dd25cb8acb3e753','执行等待',1692540629263,1797690039955),(3,'3dcd3dc023234abc8892001426d1d3ec','部署','d595a3d55b4e47978dd25cb8acb3e753','代码部署',1692540643877,1797690046028),(4,'ce78243933964da78c09c9122c043053','用例任务','d595a3d55b4e47978dd25cb8acb3e753','用例任务测试',1692540667088,1797690053721),(5,'5851a43339974fa6b9100c7509502a21','人工卡点','d595a3d55b4e47978dd25cb8acb3e753','人工卡点',1692540686733,1692540686733),(7,'7b1c9e4d2f8a4c6e9b3d5a7f1e2c4d68','制品上传','d595a3d55b4e47978dd25cb8acb3e753','将构建产物上传为制品',1766112000000,1766112000000),(8,'a1b2c3d4e5f64789a0b1c2d3e4f5a601','PR审核','d595a3d55b4e47978dd25cb8acb3e753','同步Git平台PR的审核(CR)状态并推进节点',1766400000000,1766400000000),(9,'a1b2c3d4e5f64789a0b1c2d3e4f5a602','合并PR','d595a3d55b4e47978dd25cb8acb3e753','在Git平台自动合并PR并按需创建tag与删除源分支',1766400000000,1766400000000);
/*!40000 ALTER TABLE `node_bind` ENABLE KEYS */;
UNLOCK TABLES;

--
-- Table structure for table `node_config`
--

DROP TABLE IF EXISTS `node_config`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `node_config` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `config_id` varchar(64) NOT NULL COMMENT '配置ID',
  `config_name` varchar(100) NOT NULL COMMENT '配置名称',
  `type` int DEFAULT NULL COMMENT '配置类型',
  `config_detail` text COMMENT '配置详情',
  `sort_order` int DEFAULT NULL COMMENT '排序',
  `create_time` bigint NOT NULL COMMENT '创建时间',
  `update_time` bigint DEFAULT NULL COMMENT '修改时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_config_id` (`config_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Dumping data for table `node_config`
--

LOCK TABLES `node_config` WRITE;
/*!40000 ALTER TABLE `node_config` DISABLE KEYS */;
/*!40000 ALTER TABLE `node_config` ENABLE KEYS */;
UNLOCK TABLES;

--
-- Table structure for table `node_record`
--

DROP TABLE IF EXISTS `node_record`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `node_record` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `node_id` varchar(64) NOT NULL COMMENT '节点Id',
  `record_id` varchar(64) NOT NULL COMMENT '记录Id',
  `history_id` varchar(64) NOT NULL COMMENT '历史流水线记录Id',
  `code` int DEFAULT NULL COMMENT '处理结果状态码',
  `record_result` text COMMENT '任务处理结果',
  `context` text COMMENT '任务执行上下文,作用域整个流水线',
  `status` int NOT NULL DEFAULT '1' COMMENT '任务状态',
  `create_time` bigint NOT NULL COMMENT '创建时间',
  `update_time` bigint DEFAULT NULL COMMENT '修改时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_history_node` (`history_id`,`node_id`),
  KEY `idx_record_id` (`record_id`),
  KEY `idx_node_id` (`node_id`)
) ENGINE=InnoDB AUTO_INCREMENT=2135974006610567170 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Dumping data for table `node_record`
--

LOCK TABLES `node_record` WRITE;
/*!40000 ALTER TABLE `node_record` DISABLE KEYS */;
INSERT INTO `node_record` VALUES (2135310623129325570,'b923e41340b44590a4c2f1d08527cc77','56c82b2795b74ee4bf919f36eed9b787','47587a2a28594742a9264eea5aae5d99',NULL,'[\"PR审核查询失败：无法连接Windy服务\"]',NULL,2,1797932699363,1797932700799),(2135318720249970690,'b923e41340b44590a4c2f1d08527cc77','ff6db270aef346b096574405899eccc3','2416e1bee6e7442ca8475086fdedeb90',NULL,'[\"PR审核查询失败：无法连接Windy服务\"]',NULL,2,1797934629868,1797934629895),(2135318720853950465,'f58303f91cf5423f9f25c363b5474570','0bda6043c0b643d980e66434437441b1','2416e1bee6e7442ca8475086fdedeb90',0,'[\"构建中\",\"======= 拉取代码: https://github.com/languyue/windy-demo.git\",\"======= 拉取分支: [develop_test]\",\"======= 拉取代码完成\",\"执行构建命令: /Users/guyuelan/soft/maven/bin/mvn -B -ntp -DskipTests -Dmaven.repo.local=/Users/guyuelan/qoder/devops/source_shell/client/windy/maven-repo/shard-0 package\",\"[INFO] Scanning for projects...\",\"[INFO] \",\"[INFO] ---------------------------< com.windy:demo >---------------------------\",\"[INFO] Building demo 1.0.0-SNAPSHOT\",\"[INFO]   from pom.xml\",\"[INFO] --------------------------------[ jar ]---------------------------------\",\"[INFO] \",\"[INFO] --- resources:3.1.0:resources (default-resources) @ demo ---\",\"[INFO] Using \'UTF-8\' encoding to copy filtered resources.\",\"[INFO] Copying 1 resource\",\"[INFO] Copying 0 resource\",\"[INFO] \",\"[INFO] --- compiler:3.8.1:compile (default-compile) @ demo ---\",\"[INFO] Changes detected - recompiling the module!\",\"[INFO] Compiling 4 source files to /Users/guyuelan/qoder/devops/source_shell/client/windy/build/windy-demo/0bda6043c0b643d980e66434437441b1/target/classes\",\"[INFO] \",\"[INFO] --- resources:3.1.0:testResources (default-testResources) @ demo ---\",\"[INFO] Using \'UTF-8\' encoding to copy filtered resources.\",\"[INFO] skip non existing resourceDirectory /Users/guyuelan/qoder/devops/source_shell/client/windy/build/windy-demo/0bda6043c0b643d980e66434437441b1/src/test/resources\",\"[INFO] \",\"[INFO] --- compiler:3.8.1:testCompile (default-testCompile) @ demo ---\",\"[INFO] No sources to compile\",\"[INFO] \",\"[INFO] --- surefire:2.22.2:test (default-test) @ demo ---\",\"[INFO] Tests are skipped.\",\"[INFO] \",\"[INFO] --- jar:3.2.0:jar (default-jar) @ demo ---\",\"[INFO] Building jar: /Users/guyuelan/qoder/devops/source_shell/client/windy/build/windy-demo/0bda6043c0b643d980e66434437441b1/target/demo-1.0.0-SNAPSHOT.jar\",\"[INFO] \",\"[INFO] --- spring-boot:2.3.0.RELEASE:repackage (repackage) @ demo ---\",\"[INFO] Replacing main artifact with repackaged archive\",\"[INFO] ------------------------------------------------------------------------\",\"[INFO] BUILD SUCCESS\",\"[INFO] ------------------------------------------------------------------------\",\"[INFO] Total time:  0.821 s\",\"[INFO] Finished at: 2026-12-22T18:17:12+08:00\",\"[INFO] ------------------------------------------------------------------------\",\"======= 代码产物构建完成 状态码: 0\",\"构建成功\"]','{\"buildFilePath\":\"/Users/guyuelan/qoder/devops/source_shell/client/windy/build/windy-demo/0bda6043c0b643d980e66434437441b1/deploy\",\"imageName\":\"\",\"buildRevision\":\"\",\"buildPomPath\":\"/Users/guyuelan/qoder/devops/source_shell/client/windy/build/windy-demo/0bda6043c0b643d980e66434437441b1/pom.xml\",\"serviceName\":\"windy-demo\",\"buildToolPath\":\"/Users/guyuelan/soft/maven\"}',1,0,1797934635087),(2135319023812722690,'b923e41340b44590a4c2f1d08527cc77','488e097974c44611ae000eaa4af266a5','e62d4af998da42b3bd88899d2e53ea94',NULL,'[\"停止运行\"]',NULL,6,1797934702242,1797934707288),(2135319023863054338,'f58303f91cf5423f9f25c363b5474570','ebc7821002d34be581ca3ebffdb02eef','e62d4af998da42b3bd88899d2e53ea94',0,'[\"构建中\",\"======= 拉取代码: https://github.com/languyue/windy-demo.git\",\"======= 拉取分支: [develop_test]\",\"======= 拉取代码完成\",\"执行构建命令: /Users/guyuelan/soft/maven/bin/mvn -B -ntp -DskipTests -Dmaven.repo.local=/Users/guyuelan/qoder/devops/source_shell/client/windy/maven-repo/shard-1 package\",\"[INFO] Scanning for projects...\",\"[INFO] \",\"[INFO] ---------------------------< com.windy:demo >---------------------------\",\"[INFO] Building demo 1.0.0-SNAPSHOT\",\"[INFO]   from pom.xml\",\"[INFO] --------------------------------[ jar ]---------------------------------\",\"[INFO] \",\"[INFO] --- resources:3.1.0:resources (default-resources) @ demo ---\",\"[INFO] Using \'UTF-8\' encoding to copy filtered resources.\",\"[INFO] Copying 1 resource\",\"[INFO] Copying 0 resource\",\"[INFO] \",\"[INFO] --- compiler:3.8.1:compile (default-compile) @ demo ---\",\"[INFO] Changes detected - recompiling the module!\",\"[INFO] Compiling 4 source files to /Users/guyuelan/qoder/devops/source_shell/client/windy/build/windy-demo/ebc7821002d34be581ca3ebffdb02eef/target/classes\",\"[INFO] \",\"[INFO] --- resources:3.1.0:testResources (default-testResources) @ demo ---\",\"[INFO] Using \'UTF-8\' encoding to copy filtered resources.\",\"[INFO] skip non existing resourceDirectory /Users/guyuelan/qoder/devops/source_shell/client/windy/build/windy-demo/ebc7821002d34be581ca3ebffdb02eef/src/test/resources\",\"[INFO] \",\"[INFO] --- compiler:3.8.1:testCompile (default-testCompile) @ demo ---\",\"[INFO] No sources to compile\",\"[INFO] \",\"[INFO] --- surefire:2.22.2:test (default-test) @ demo ---\",\"[INFO] Tests are skipped.\",\"[INFO] \",\"[INFO] --- jar:3.2.0:jar (default-jar) @ demo ---\",\"[INFO] Building jar: /Users/guyuelan/qoder/devops/source_shell/client/windy/build/windy-demo/ebc7821002d34be581ca3ebffdb02eef/target/demo-1.0.0-SNAPSHOT.jar\",\"[INFO] \",\"[INFO] --- spring-boot:2.3.0.RELEASE:repackage (repackage) @ demo ---\",\"[INFO] Replacing main artifact with repackaged archive\",\"[INFO] ------------------------------------------------------------------------\",\"[INFO] BUILD SUCCESS\",\"[INFO] ------------------------------------------------------------------------\",\"[INFO] Total time:  0.845 s\",\"[INFO] Finished at: 2026-12-22T18:18:24+08:00\",\"[INFO] ------------------------------------------------------------------------\",\"======= 代码产物构建完成 状态码: 0\",\"构建成功\"]','{\"buildFilePath\":\"/Users/guyuelan/qoder/devops/source_shell/client/windy/build/windy-demo/ebc7821002d34be581ca3ebffdb02eef/deploy\",\"imageName\":\"\",\"buildRevision\":\"\",\"buildPomPath\":\"/Users/guyuelan/qoder/devops/source_shell/client/windy/build/windy-demo/ebc7821002d34be581ca3ebffdb02eef/pom.xml\",\"serviceName\":\"windy-demo\",\"buildToolPath\":\"/Users/guyuelan/soft/maven\"}',1,0,1797934707262),(2135319545848360962,'b923e41340b44590a4c2f1d08527cc77','8f4d9c2ffb494c6599b883f41586f642','a27b6aff1e244fc09b9cf7223b00fc1e',NULL,'[\"停止运行\"]',NULL,6,1797934826705,1797934831957),(2135319546515255297,'f58303f91cf5423f9f25c363b5474570','3bd2388a0a574b4aa2459cd919973a50','a27b6aff1e244fc09b9cf7223b00fc1e',0,'[\"构建中\",\"======= 拉取代码: https://github.com/languyue/windy-demo.git\",\"======= 拉取分支: [develop_test]\",\"======= 拉取代码完成\",\"执行构建命令: /Users/guyuelan/soft/maven/bin/mvn -B -ntp -DskipTests -Dmaven.repo.local=/Users/guyuelan/qoder/devops/source_shell/client/windy/maven-repo/shard-0 package\",\"[INFO] Scanning for projects...\",\"[INFO] \",\"[INFO] ---------------------------< com.windy:demo >---------------------------\",\"[INFO] Building demo 1.0.0-SNAPSHOT\",\"[INFO]   from pom.xml\",\"[INFO] --------------------------------[ jar ]---------------------------------\",\"[INFO] \",\"[INFO] --- resources:3.1.0:resources (default-resources) @ demo ---\",\"[INFO] Using \'UTF-8\' encoding to copy filtered resources.\",\"[INFO] Copying 1 resource\",\"[INFO] Copying 0 resource\",\"[INFO] \",\"[INFO] --- compiler:3.8.1:compile (default-compile) @ demo ---\",\"[INFO] Changes detected - recompiling the module!\",\"[INFO] Compiling 4 source files to /Users/guyuelan/qoder/devops/source_shell/client/windy/build/windy-demo/3bd2388a0a574b4aa2459cd919973a50/target/classes\",\"[INFO] \",\"[INFO] --- resources:3.1.0:testResources (default-testResources) @ demo ---\",\"[INFO] Using \'UTF-8\' encoding to copy filtered resources.\",\"[INFO] skip non existing resourceDirectory /Users/guyuelan/qoder/devops/source_shell/client/windy/build/windy-demo/3bd2388a0a574b4aa2459cd919973a50/src/test/resources\",\"[INFO] \",\"[INFO] --- compiler:3.8.1:testCompile (default-testCompile) @ demo ---\",\"[INFO] No sources to compile\",\"[INFO] \",\"[INFO] --- surefire:2.22.2:test (default-test) @ demo ---\",\"[INFO] Tests are skipped.\",\"[INFO] \",\"[INFO] --- jar:3.2.0:jar (default-jar) @ demo ---\",\"[INFO] Building jar: /Users/guyuelan/qoder/devops/source_shell/client/windy/build/windy-demo/3bd2388a0a574b4aa2459cd919973a50/target/demo-1.0.0-SNAPSHOT.jar\",\"[INFO] \",\"[INFO] --- spring-boot:2.3.0.RELEASE:repackage (repackage) @ demo ---\",\"[INFO] Replacing main artifact with repackaged archive\",\"[INFO] ------------------------------------------------------------------------\",\"[INFO] BUILD SUCCESS\",\"[INFO] ------------------------------------------------------------------------\",\"[INFO] Total time:  0.756 s\",\"[INFO] Finished at: 2026-12-22T18:20:29+08:00\",\"[INFO] ------------------------------------------------------------------------\",\"======= 代码产物构建完成 状态码: 0\",\"构建成功\"]','{\"buildFilePath\":\"/Users/guyuelan/qoder/devops/source_shell/client/windy/build/windy-demo/3bd2388a0a574b4aa2459cd919973a50/deploy\",\"imageName\":\"\",\"buildRevision\":\"\",\"buildPomPath\":\"/Users/guyuelan/qoder/devops/source_shell/client/windy/build/windy-demo/3bd2388a0a574b4aa2459cd919973a50/pom.xml\",\"serviceName\":\"windy-demo\",\"buildToolPath\":\"/Users/guyuelan/soft/maven\"}',1,0,1797934831916),(2135319567834902530,'a85e17f223d54030ae60615349468227','223185120ca144168359f499fec07219','a27b6aff1e244fc09b9cf7223b00fc1e',0,'[\"execute error: 部署环境参数准备失败，请检查目标环境配置及端口段设置\"]',NULL,2,0,1797934831949),(2135319953689899009,'b923e41340b44590a4c2f1d08527cc77','4287a909103c4f5b817740bc336c0b10','aaa7128a2f074c41990291edd691b0a7',NULL,'[\"停止运行\"]',NULL,6,1797934923942,1797934939097),(2135319953736036354,'f58303f91cf5423f9f25c363b5474570','345c13118ef6495eb18c323dc05ae318','aaa7128a2f074c41990291edd691b0a7',0,'[\"构建中\",\"======= 拉取代码: https://github.com/languyue/windy-demo.git\",\"======= 拉取分支: [develop_test]\",\"======= 拉取代码完成\",\"执行构建命令: /Users/guyuelan/soft/maven/bin/mvn -B -ntp -DskipTests -Dmaven.repo.local=/Users/guyuelan/qoder/devops/source_shell/client/windy/maven-repo/shard-1 package\",\"[INFO] Scanning for projects...\",\"[INFO] \",\"[INFO] ---------------------------< com.windy:demo >---------------------------\",\"[INFO] Building demo 1.0.0-SNAPSHOT\",\"[INFO]   from pom.xml\",\"[INFO] --------------------------------[ jar ]---------------------------------\",\"[INFO] \",\"[INFO] --- resources:3.1.0:resources (default-resources) @ demo ---\",\"[INFO] Using \'UTF-8\' encoding to copy filtered resources.\",\"[INFO] Copying 1 resource\",\"[INFO] Copying 0 resource\",\"[INFO] \",\"[INFO] --- compiler:3.8.1:compile (default-compile) @ demo ---\",\"[INFO] Changes detected - recompiling the module!\",\"[INFO] Compiling 4 source files to /Users/guyuelan/qoder/devops/source_shell/client/windy/build/windy-demo/345c13118ef6495eb18c323dc05ae318/target/classes\",\"[INFO] \",\"[INFO] --- resources:3.1.0:testResources (default-testResources) @ demo ---\",\"[INFO] Using \'UTF-8\' encoding to copy filtered resources.\",\"[INFO] skip non existing resourceDirectory /Users/guyuelan/qoder/devops/source_shell/client/windy/build/windy-demo/345c13118ef6495eb18c323dc05ae318/src/test/resources\",\"[INFO] \",\"[INFO] --- compiler:3.8.1:testCompile (default-testCompile) @ demo ---\",\"[INFO] No sources to compile\",\"[INFO] \",\"[INFO] --- surefire:2.22.2:test (default-test) @ demo ---\",\"[INFO] Tests are skipped.\",\"[INFO] \",\"[INFO] --- jar:3.2.0:jar (default-jar) @ demo ---\",\"[INFO] Building jar: /Users/guyuelan/qoder/devops/source_shell/client/windy/build/windy-demo/345c13118ef6495eb18c323dc05ae318/target/demo-1.0.0-SNAPSHOT.jar\",\"[INFO] \",\"[INFO] --- spring-boot:2.3.0.RELEASE:repackage (repackage) @ demo ---\",\"[INFO] Replacing main artifact with repackaged archive\",\"[INFO] ------------------------------------------------------------------------\",\"[INFO] BUILD SUCCESS\",\"[INFO] ------------------------------------------------------------------------\",\"[INFO] Total time:  0.800 s\",\"[INFO] Finished at: 2026-12-22T18:22:06+08:00\",\"[INFO] ------------------------------------------------------------------------\",\"======= 代码产物构建完成 状态码: 0\",\"构建成功\"]','{\"buildFilePath\":\"/Users/guyuelan/qoder/devops/source_shell/client/windy/build/windy-demo/345c13118ef6495eb18c323dc05ae318/deploy\",\"imageName\":\"\",\"buildRevision\":\"\",\"buildPomPath\":\"/Users/guyuelan/qoder/devops/source_shell/client/windy/build/windy-demo/345c13118ef6495eb18c323dc05ae318/pom.xml\",\"serviceName\":\"windy-demo\",\"buildToolPath\":\"/Users/guyuelan/soft/maven\"}',1,0,1797934928962),(2135319974955020289,'a85e17f223d54030ae60615349468227','a85496efbd784b7ebdda5f76ef7a5397','aaa7128a2f074c41990291edd691b0a7',0,'[\"运行中\",\"trigger node task error: com.jcraft.jsch.JSchException: connection is closed by foreign host\",\"com.jcraft.jsch.Session.connect(Session.java:269)\",\"com.jcraft.jsch.Session.connect(Session.java:183)\",\"com.zj.client.handler.pipeline.deploy.jar.JarDeploy.connectServer(JarDeploy.java:103)\",\"com.zj.client.handler.pipeline.deploy.jar.JarDeploy.deploy(JarDeploy.java:58)\",\"com.zj.client.handler.pipeline.deploy.jar.JarDeploy.deploy(JarDeploy.java:39)\",\"com.zj.client.handler.pipeline.executer.trigger.strategy.DeployTrigger.triggerRun(DeployTrigger.java:112)\",\"com.zj.client.handler.pipeline.executer.trigger.strategy.DeployTrigger.triggerRun(DeployTrigger.java:61)\",\"com.zj.client.handler.pipeline.executer.NodeExecutor.runTrigger(NodeExecutor.java:93)\",\"com.zj.client.handler.pipeline.executer.NodeExecutor.runNodeTask(NodeExecutor.java:71)\",\"com.zj.client.handler.pipeline.executer.ExecuteProxy.lambda$runNode$0(ExecuteProxy.java:74)\",\"java.base/java.util.concurrent.CompletableFuture$AsyncSupply.run(CompletableFuture.java:1700)\",\"com.zj.common.concurrent.WindyThreadPool$TrackedRunnable.run(WindyThreadPool.java:227)\",\"com.zj.common.digest.DigestExecutors.lambda$wrap$0(DigestExecutors.java:25)\",\"com.zj.common.concurrent.WrapperRunnable.lambda$wrapper$1(WrapperRunnable.java:45)\",\"java.base/java.util.concurrent.ThreadPoolExecutor.runWorker(ThreadPoolExecutor.java:1128)\",\"java.base/java.util.concurrent.ThreadPoolExecutor$Worker.run(ThreadPoolExecutor.java:628)\",\"java.base/java.lang.Thread.run(Thread.java:829)\"]',NULL,2,0,1797934939038),(2135621394992295938,'b923e41340b44590a4c2f1d08527cc77','38f7694235cb4d24848d45ad0f024580','3346641d61a240e3906c6e1cc8aec4d5',NULL,'[\"停止运行\"]',NULL,6,1798006793150,1798007106783),(2135621395034238977,'f58303f91cf5423f9f25c363b5474570','fa372dd6f40844fa82271f528fb81ad1','3346641d61a240e3906c6e1cc8aec4d5',0,'[\"构建中\",\"======= 拉取代码: https://github.com/languyue/windy-demo.git\",\"======= 拉取分支: [develop_test]\",\"======= 拉取代码完成\",\"执行构建命令: /Users/guyuelan/soft/maven/bin/mvn -B -ntp -DskipTests -Dmaven.repo.local=/Users/guyuelan/qoder/devops/source_shell/client/windy/maven-repo/shard-2 package\",\"[INFO] Scanning for projects...\",\"[INFO] \",\"[INFO] ---------------------------< com.windy:demo >---------------------------\",\"[INFO] Building demo 1.0.0-SNAPSHOT\",\"[INFO]   from pom.xml\",\"[INFO] --------------------------------[ jar ]---------------------------------\",\"[INFO] \",\"[INFO] --- resources:3.1.0:resources (default-resources) @ demo ---\",\"[INFO] Using \'UTF-8\' encoding to copy filtered resources.\",\"[INFO] Copying 1 resource\",\"[INFO] Copying 0 resource\",\"[INFO] \",\"[INFO] --- compiler:3.8.1:compile (default-compile) @ demo ---\",\"[INFO] Changes detected - recompiling the module!\",\"[INFO] Compiling 4 source files to /Users/guyuelan/qoder/devops/source_shell/client/windy/build/windy-demo/fa372dd6f40844fa82271f528fb81ad1/target/classes\",\"[INFO] \",\"[INFO] --- resources:3.1.0:testResources (default-testResources) @ demo ---\",\"[INFO] Using \'UTF-8\' encoding to copy filtered resources.\",\"[INFO] skip non existing resourceDirectory /Users/guyuelan/qoder/devops/source_shell/client/windy/build/windy-demo/fa372dd6f40844fa82271f528fb81ad1/src/test/resources\",\"[INFO] \",\"[INFO] --- compiler:3.8.1:testCompile (default-testCompile) @ demo ---\",\"[INFO] No sources to compile\",\"[INFO] \",\"[INFO] --- surefire:2.22.2:test (default-test) @ demo ---\",\"[INFO] Tests are skipped.\",\"[INFO] \",\"[INFO] --- jar:3.2.0:jar (default-jar) @ demo ---\",\"[INFO] Building jar: /Users/guyuelan/qoder/devops/source_shell/client/windy/build/windy-demo/fa372dd6f40844fa82271f528fb81ad1/target/demo-1.0.0-SNAPSHOT.jar\",\"[INFO] \",\"[INFO] --- spring-boot:2.3.0.RELEASE:repackage (repackage) @ demo ---\",\"[INFO] Replacing main artifact with repackaged archive\",\"[INFO] ------------------------------------------------------------------------\",\"[INFO] BUILD SUCCESS\",\"[INFO] ------------------------------------------------------------------------\",\"[INFO] Total time:  0.924 s\",\"[INFO] Finished at: 2026-12-23T14:19:56+08:00\",\"[INFO] ------------------------------------------------------------------------\",\"======= 代码产物构建完成 状态码: 0\",\"构建成功\"]','{\"buildFilePath\":\"/Users/guyuelan/qoder/devops/source_shell/client/windy/build/windy-demo/fa372dd6f40844fa82271f528fb81ad1/deploy\",\"imageName\":\"\",\"buildRevision\":\"\",\"buildPomPath\":\"/Users/guyuelan/qoder/devops/source_shell/client/windy/build/windy-demo/fa372dd6f40844fa82271f528fb81ad1/pom.xml\",\"serviceName\":\"windy-demo\",\"buildToolPath\":\"/Users/guyuelan/soft/maven\"}',1,0,1798006798164),(2135621416144171009,'a85e17f223d54030ae60615349468227','ffc5d6970d3d470080ba437b5b243ee6','3346641d61a240e3906c6e1cc8aec4d5',0,'[\"运行中\",\"=====已连接到远程SSH服务\",\"=====推送至远程服务: demo-1.0.0-SNAPSHOT.jar\",\"=====已执行启动脚本\",\"=====执行脚本结果：0\",\"处理成功\"]',NULL,1,0,1798006806495),(2135621451212746753,'cdf1a731e2fb4346a2b2ab8516ca0b6f','6d14fffce18747a69c0e6e7a36a04b2c','3346641d61a240e3906c6e1cc8aec4d5',0,'[\"等待执行结果\"]',NULL,1,0,1798007106755),(2135622710405722113,'7a3cb86cc97943cc8a3dd3978b4c3add','754df7da45a1486d9d0fec4e805503e0','3346641d61a240e3906c6e1cc8aec4d5',0,'[\"execute error: pipeline trigger feature task error\"]',NULL,2,0,1798007106778);
/*!40000 ALTER TABLE `node_record` ENABLE KEYS */;
UNLOCK TABLES;

--
-- Table structure for table `optimistic_lock`
--

DROP TABLE IF EXISTS `optimistic_lock`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `optimistic_lock` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `biz_code` varchar(60) NOT NULL COMMENT '定时业务类型',
  `node_name` varchar(100) DEFAULT NULL COMMENT '实例节点名称',
  `ip` varchar(45) DEFAULT NULL COMMENT '节点ip',
  `start_time` bigint DEFAULT NULL COMMENT '持有锁开始时间',
  `end_time` bigint DEFAULT NULL COMMENT '持有锁结束时间',
  `version` bigint DEFAULT NULL COMMENT '乐观锁版本',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_biz_code` (`biz_code`)
) ENGINE=InnoDB AUTO_INCREMENT=2136419138290892802 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='分布式乐观锁';
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Dumping data for table `optimistic_lock`
--

LOCK TABLES `optimistic_lock` WRITE;
/*!40000 ALTER TABLE `optimistic_lock` DISABLE KEYS */;
/*!40000 ALTER TABLE `optimistic_lock` ENABLE KEYS */;
UNLOCK TABLES;

--
-- Table structure for table `password_reset_request`
--

DROP TABLE IF EXISTS `password_reset_request`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `password_reset_request` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `request_id` varchar(64) NOT NULL COMMENT '申请ID',
  `user_id` varchar(64) NOT NULL COMMENT '申请用户ID',
  `user_name` varchar(255) NOT NULL COMMENT '申请用户名',
  `status` tinyint NOT NULL DEFAULT '0' COMMENT '处理状态 0 待处理 1 已完成 2 已取消',
  `request_ip` varchar(64) DEFAULT NULL COMMENT '申请来源IP',
  `handle_by` varchar(64) DEFAULT NULL COMMENT '处理人ID',
  `handle_by_name` varchar(255) DEFAULT NULL COMMENT '处理人昵称',
  `remark` varchar(512) DEFAULT NULL COMMENT '处理备注',
  `create_time` bigint NOT NULL COMMENT '创建时间戳(毫秒)',
  `update_time` bigint NOT NULL COMMENT '更新时间戳(毫秒)',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_request_id` (`request_id`),
  KEY `idx_request_user_id` (`user_id`),
  KEY `idx_request_status` (`status`)
) ENGINE=InnoDB AUTO_INCREMENT=2134288761515933698 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='忘记密码找回申请';
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Dumping data for table `password_reset_request`
--

LOCK TABLES `password_reset_request` WRITE;
/*!40000 ALTER TABLE `password_reset_request` DISABLE KEYS */;
/*!40000 ALTER TABLE `password_reset_request` ENABLE KEYS */;
UNLOCK TABLES;

--
-- Table structure for table `pipeline`
--

DROP TABLE IF EXISTS `pipeline`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `pipeline` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `pipeline_id` varchar(64) NOT NULL DEFAULT '' COMMENT '流水线ID',
  `pipeline_name` varchar(100) DEFAULT NULL COMMENT '流水线名称',
  `service_id` varchar(100) NOT NULL COMMENT '服务Id',
  `pipeline_type` int DEFAULT NULL COMMENT '流水线类型 1 发布流水线 2 每日构建流水线 3 个人流水线',
  `config` text COMMENT '流水线配置信息',
  `execute_type` int DEFAULT NULL COMMENT '执行方式 1 手动执行 2push 3merge',
  `pipeline_status` int DEFAULT '1' COMMENT '流水线状态',
  `template_id` varchar(64) DEFAULT NULL COMMENT '来源模版ID，手工创建为空',
  `template_name` varchar(128) DEFAULT NULL COMMENT '模版名称快照，模版删除后仍可展示',
  `scope` varchar(16) NOT NULL DEFAULT 'service' COMMENT '流水线归属 system=全局默认 service=服务或应用专用',
  `stage` varchar(16) DEFAULT NULL COMMENT '适用阶段 dev/staging/prod，手工流水线为空',
  `create_time` bigint NOT NULL COMMENT '创建时间',
  `update_time` bigint DEFAULT NULL COMMENT '更新时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_pipeline_id` (`pipeline_id`),
  KEY `idx_service_id` (`service_id`)
) ENGINE=InnoDB AUTO_INCREMENT=2135294986101276674 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Dumping data for table `pipeline`
--

LOCK TABLES `pipeline` WRITE;
/*!40000 ALTER TABLE `pipeline` DISABLE KEYS */;
INSERT INTO `pipeline` VALUES (1926164053487538178,'e9750851db224383b49a0952d8bf1245','演示开发流水线','db1734070f864206821a8b0ce3b6ccfe',3,NULL,1,1,NULL,NULL,'service','dev',1748068271385,1748068271385),(1926191554507173890,'4dd645438ba6496590be022af87e662b','演示流水线关联自动测试','db1734070f864206821a8b0ce3b6ccfe',3,NULL,1,1,NULL,NULL,'service','dev',1748074828156,1748074828156),(2133579807889084418,'112cbd671bba4d2398c9a19bf4e745a3','测试流水线模版-dev','db1734070f864206821a8b0ce3b6ccfe',4,NULL,1,1,'c48f1fec4dff481e97c3e446ccf3f98c','测试流水线模版','service','dev',1797520040852,1797768077106),(2134863284619010050,'c3d55d4863a0456592b56d2a2b10c7cd','预发环境统一流水线','',4,NULL,1,1,'370313d1f3694310a64ffdb14e86c3d2','预发模版','system','staging',1797826045544,1797826045544),(2134952478297141249,'bbeea5c540e54e978138640893ccd242','windy-demo-预发流水线','db1734070f864206821a8b0ce3b6ccfe',4,NULL,1,1,'370313d1f3694310a64ffdb14e86c3d2','预发模版','service','staging',1797847310978,1797847825155),(2134994471864872962,'85388d6e790546098860b09c5dd2b960','windy-demo-生产线流水线','db1734070f864206821a8b0ce3b6ccfe',4,NULL,1,1,'dec71d884a6d4bcbae6ce0b52ecc3a1a','生产流水线','service','prod',1797857323024,1798095610350),(2135294986101276673,'42ae01b100a24c0eb5316e1adc44c18c','windy-demo-PR发布流水线','db1734070f864206821a8b0ce3b6ccfe',4,NULL,1,1,'473c0d7703f8427da17f4ade6a0b55dd','发布流水线','service','pr',1797928971204,1797928971204);
/*!40000 ALTER TABLE `pipeline` ENABLE KEYS */;
UNLOCK TABLES;

--
-- Table structure for table `pipeline_action`
--

DROP TABLE IF EXISTS `pipeline_action`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `pipeline_action` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `action_id` varchar(100) NOT NULL COMMENT '执行点ID',
  `action_name` varchar(100) NOT NULL COMMENT '配置名称',
  `node_id` varchar(100) DEFAULT NULL COMMENT '执行点类型',
  `action_url` varchar(1000) DEFAULT NULL COMMENT '请求地址',
  `param_detail` text COMMENT '配置详情',
  `query_url` varchar(1000) DEFAULT NULL COMMENT '请求地址',
  `result` text COMMENT '响应结果比较',
  `description` varchar(500) DEFAULT NULL COMMENT '执行点描述',
  `execute_type` varchar(10) NOT NULL COMMENT '执行类型',
  `create_time` bigint NOT NULL COMMENT '创建时间',
  `update_time` bigint DEFAULT NULL COMMENT '修改时间',
  `headers` text COMMENT '节点触发的header',
  `query_expression` text COMMENT '查询结果比较表达式',
  `body_type` varchar(50) DEFAULT NULL COMMENT '节点触发任务http的body类型',
  `method` varchar(10) DEFAULT NULL COMMENT '节点HTTP请求方式',
  `script` text COMMENT '节点执行脚本',
  `definition` longtext COMMENT '执行定义JSON（v2结构）',
  `definition_version` int NOT NULL DEFAULT '1' COMMENT '定义版本 1旧结构 2definition',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_action_id` (`action_id`),
  KEY `idx_node_id` (`node_id`)
) ENGINE=InnoDB AUTO_INCREMENT=2135950253688193026 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Dumping data for table `pipeline_action`
--

LOCK TABLES `pipeline_action` WRITE;
/*!40000 ALTER TABLE `pipeline_action` DISABLE KEYS */;
INSERT INTO `pipeline_action` VALUES (1,'62a0f23ab666417e9a7116d4e78a70a4','代码构建','07db7de5f7df4b7fa570ef9b14af24e9',NULL,'[{\"description\":\"构建文件相对路径\",\"name\":\"pomPath\",\"value\":\"pom.xml\"}]',NULL,'[{\"compareKey\":\"status\",\"description\":\"构建状态\",\"operator\":\"=\",\"showCompare\":false,\"value\":\"1\",\"valueType\":\"Integer\"}]','代码构建','BUILD',1692539956836,1692539956836,NULL,NULL,NULL,NULL,NULL,NULL,1),(2,'304d5182969945dda37bf974bc322c83','等待执行','a13bf21127284a348ae151e78bbecc0c',NULL,'[{\"description\":\"节点等待时长\",\"name\":\"waitTime\",\"value\":\"300\"}]',NULL,'[]','这个节点可以用于两个任务之间不期望立即执行的场景，比如部署与测试功能一般可在服务部署之后等待5min然后再开始功能测试。','WAIT',1692540079424,1692540079424,NULL,NULL,NULL,NULL,NULL,NULL,1),(3,'24a60706af63443e9721b8653b67fb3a','环境部署','3dcd3dc023234abc8892001426d1d3ec',NULL,'[{\"description\":\"环境Id\",\"name\":\"envId\",\"type\":\"select\",\"value\":\"\"}]',NULL,'[]','当前节点支持将构建好的代码部署到指定的环境，这里说的环境是在系统的环境管理中添加，流水线部署的环境可在流水线中自定义配置。','DEPLOY',1692540178899,1692540178899,NULL,NULL,NULL,NULL,NULL,NULL,1),(4,'08fd64be475c49c89daf872a540fe99e','功能测试','ce78243933964da78c09c9122c043053',NULL,'[{\"description\":\"选择任务\",\"name\":\"taskId\",\"type\":\"select\",\"value\":\"\"}]',NULL,'[{\"compareKey\":\"percent\",\"description\":\"执行成功率\",\"operator\":\">=\",\"showCompare\":true,\"value\":\"90\",\"valueType\":\"Integer\"}]','当前节点用于服务功能测试，具体的功能用例在Windy系统的“用例管理”功能中实现。测试任务在流水线中配置选择，成功率是指测试任务的成功百分比只有在测试任务达到设置值之后当前节点运行才算成功。','TEST',1692540382487,1692540382487,NULL,NULL,NULL,NULL,NULL,NULL,1),(5,'89de9bdb09a647d2b43c8c386e12d413','审批','5851a43339974fa6b9100c7509502a21',NULL,'[{\"description\":\"审批最大等待时长(秒)\",\"name\":\"maxWait\",\"value\":\"604800\"}]',NULL,'[]','这个节点用于线上发布功能，针对线上代码共在相关功能测试完成之后，由审核人员确认是否发布，这个功能是可选项。','APPROVAL',1692540478118,1692540478118,NULL,NULL,NULL,NULL,NULL,NULL,1),(6,'34dabe9de45543fdafd3031875c4d4ca','合入主干','3884dbd25e974a508554bf575648fa92',NULL,'[{\"description\":\"是否删除分支\",\"name\":\"deleteBranch\",\"value\":\"false\"}]',NULL,'[]','当前节点用于线上发布，线上发布流水线功能测试和审批都完成就可以将对应的分支合并到master节点中。','MERGE',1692540555777,1692540555777,NULL,NULL,NULL,NULL,NULL,NULL,1),(7,'5f8e2a1c9d3b4e6f8a1c3e5d7b9f2a4c','制品上传','7b1c9e4d2f8a4c6e9b3d5a7f1e2c4d68',NULL,'[]',NULL,'[]','将构建节点产生的构建产物直接上传为制品，需位于构建节点之后','ARTIFACT',1766112000000,1766112000000,NULL,NULL,NULL,NULL,NULL,NULL,1),(8,'a1b2c3d4e5f64789a0b1c2d3e4f5b601','PR审核','a1b2c3d4e5f64789a0b1c2d3e4f5a601',NULL,'[]',NULL,'[]','同步Git平台PR的CR审核状态，CR达标后节点自动通过，PR被关闭或合并后节点自动结束','PR_REVIEW',1766400000000,1766400000000,NULL,NULL,NULL,NULL,NULL,NULL,1),(9,'a1b2c3d4e5f64789a0b1c2d3e4f5b602','合并PR','a1b2c3d4e5f64789a0b1c2d3e4f5a602','','[]','','[]','审核通过且前序节点完成后自动在Git平台合并PR，支持合并后创建tag与删除源分支','PR_MERGE',1766400000000,1766400000000,'{}',NULL,'json','POST','',NULL,1),(2135950253688193025,'b63c607af34a4bc4aec7712e5b84fee6','触发Windy功能任务并判定终态',NULL,'${baseUrl}/v1/devops/feature/task/${taskId}','[{\"name\":\"taskId\",\"description\":\"Windy 功能用例任务 ID\",\"position\":\"Path\",\"value\":\"ef4a89276f4c480490c6a5b727bdde2b\"}]','${baseUrl}/v1/devops/feature/task/record/${recordId}','[{\"compareKey\":\"data.status\",\"description\":\"任务终态为成功\",\"operator\":\"=\",\"valueType\":\"Integer\",\"value\":\"1\",\"showCompare\":true},{\"compareKey\":\"data.percent\",\"description\":\"用例通过率达到 100%\",\"operator\":\"=\",\"valueType\":\"Integer\",\"value\":\"100\",\"showCompare\":true}]','通过 Windy 管理 API 触发功能用例任务，轮询任务状态并在终态按断言判定执行结果','HTTP',1798085199168,1798189989981,'{}','{\"compareKey\":\"data.status\",\"description\":\"轮询条件\",\"operator\":\"=\",\"valueType\":\"Integer\",\"value\":\"4\",\"showCompare\":true}','json','POST',NULL,'{\"envId\":\"ebb2b069e03d45c6b9f5da54758a6a70\",\"request\":{\"method\":\"POST\",\"url\":\"${baseUrl}/v1/devops/feature/task/${taskId}\",\"authType\":\"bearer\",\"auth\":{\"tokenRef\":\"${WINDY_API_TOKEN}\",\"apiKeyIn\":\"header\",\"apiKeyName\":\"X-API-Key\",\"apiKeyValue\":\"${API_KEY}\",\"username\":\"${BASIC_USER}\",\"passwordRef\":\"${BASIC_PASSWORD}\",\"oauthTokenUrl\":\"${baseUrl}/oauth/token\",\"oauthClientId\":\"${OAUTH_CLIENT_ID}\",\"oauthClientSecret\":\"${OAUTH_CLIENT_SECRET}\",\"oauthScope\":\"order.write\",\"akRef\":\"${ACCESS_KEY_ID}\",\"skRef\":\"${SIGN_SK}\",\"signAlgorithm\":\"HMAC-SHA256\"},\"pathParams\":[{\"name\":\"taskId\",\"value\":\"ef4a89276f4c480490c6a5b727bdde2b\",\"desc\":\"Windy 功能用例任务 ID\"}],\"query\":[],\"headers\":[],\"bodyType\":\"json\",\"bodyJson\":\"\",\"bodyRaw\":\"orderId=${orderId}&amount=12800\",\"formFields\":[{\"name\":\"file\",\"type\":\"file\",\"value\":\"order-${orderId}.json\",\"desc\":\"申购单文件\"}],\"poll\":{\"enabled\":true,\"method\":\"GET\",\"url\":\"${baseUrl}/v1/devops/feature/task/record/${recordId}\",\"reuseAuth\":true,\"compareKey\":\"data.status\",\"valueType\":\"Integer\",\"operator\":\"=\",\"value\":\"4\",\"intervalSec\":5,\"timeoutSec\":3600,\"backoff\":\"fixed\",\"advanced\":false,\"waitForReady\":true}},\"inputs\":[{\"key\":\"envId\",\"label\":\"调用环境\",\"valueType\":\"env\",\"required\":true,\"defaultValue\":\"ebb2b069e03d45c6b9f5da54758a6a70\",\"editable\":true,\"origin\":\"auto\",\"sources\":[\"调用环境\"],\"sourceText\":\"调用环境\"},{\"key\":\"taskId\",\"label\":\"taskId\",\"valueType\":\"string\",\"required\":true,\"defaultValue\":\"ef4a89276f4c480490c6a5b727bdde2b\",\"editable\":true,\"origin\":\"auto\",\"sources\":[\"Path 参数\",\"URL 占位符\"],\"sourceText\":\"Path 参数 / URL 占位符\"}],\"extracts\":[{\"name\":\"recordId\",\"path\":\"data\",\"source\":\"trigger\",\"desc\":\"任务执行记录 ID（触发器返回）\",\"sample\":\"rec-0001\"}],\"assertions\":[{\"compareKey\":\"data.status\",\"description\":\"任务终态为成功\",\"valueType\":\"Integer\",\"operator\":\"=\",\"value\":\"1\",\"showCompare\":true},{\"compareKey\":\"data.percent\",\"description\":\"用例通过率达到 100%\",\"valueType\":\"Integer\",\"operator\":\"=\",\"value\":\"100\",\"showCompare\":true}],\"scriptEnabled\":false,\"script\":\"// 示例：动态签名示例（编辑后生效）\\n// ctx.request.headers[\\\"X-Sign\\\"] = sign(ctx.request);\\nreturn ctx;\\n\"}',2);
/*!40000 ALTER TABLE `pipeline_action` ENABLE KEYS */;
UNLOCK TABLES;

--
-- Table structure for table `pipeline_action_env`
--

DROP TABLE IF EXISTS `pipeline_action_env`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `pipeline_action_env` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `env_id` varchar(100) NOT NULL COMMENT '调用环境ID',
  `env_name` varchar(100) NOT NULL COMMENT '调用环境名称',
  `base_url` varchar(500) DEFAULT NULL COMMENT '接口基准地址',
  `status` varchar(32) DEFAULT 'PENDING' COMMENT '环境状态 PENDING/AVAILABLE',
  `remark` varchar(500) DEFAULT NULL COMMENT '描述',
  `create_time` bigint NOT NULL COMMENT '创建时间',
  `update_time` bigint DEFAULT NULL COMMENT '修改时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_pipeline_action_env_id` (`env_id`)
) ENGINE=InnoDB AUTO_INCREMENT=2135949766700138498 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='Action调用环境';
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Dumping data for table `pipeline_action_env`
--

LOCK TABLES `pipeline_action_env` WRITE;
/*!40000 ALTER TABLE `pipeline_action_env` DISABLE KEYS */;
INSERT INTO `pipeline_action_env` VALUES (2135949766700138497,'ebb2b069e03d45c6b9f5da54758a6a70','Windy 本地 API 调用环境','http://localhost:9768','AVAILABLE','调用本机 Windy Console API，用于触发功能任务并轮询状态',1798085083064,1798085190207);
/*!40000 ALTER TABLE `pipeline_action_env` ENABLE KEYS */;
UNLOCK TABLES;

--
-- Table structure for table `pipeline_action_env_var`
--

DROP TABLE IF EXISTS `pipeline_action_env_var`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `pipeline_action_env_var` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `variable_id` varchar(100) NOT NULL COMMENT '变量ID',
  `env_id` varchar(100) NOT NULL COMMENT '调用环境ID',
  `var_key` varchar(100) NOT NULL COMMENT '变量名',
  `var_value` text COMMENT '变量值（敏感变量为密文）',
  `is_secret` int NOT NULL DEFAULT '0' COMMENT '是否敏感 0否 1是',
  `description` varchar(500) DEFAULT NULL COMMENT '变量描述',
  `create_time` bigint NOT NULL COMMENT '创建时间',
  `update_time` bigint DEFAULT NULL COMMENT '修改时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_pipeline_action_env_var_key` (`env_id`,`var_key`)
) ENGINE=InnoDB AUTO_INCREMENT=2136360824044584962 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='Action调用环境变量';
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Dumping data for table `pipeline_action_env_var`
--

LOCK TABLES `pipeline_action_env_var` WRITE;
/*!40000 ALTER TABLE `pipeline_action_env_var` DISABLE KEYS */;
INSERT INTO `pipeline_action_env_var` VALUES (2135949766742081538,'00917867ce8f4a7da4ac043bf1ce6a29','ebb2b069e03d45c6b9f5da54758a6a70','baseUrl','http://localhost:9768',0,'接口基准地址',1798085083074,1798085083074),(2136360824044584961,'d3d3429e590f4e2a8215a1ce9da54ee3','ebb2b069e03d45c6b9f5da54758a6a70','WINDY_API_TOKEN','wdy_998dcacc04db9ce92df3c1876fe3b8d18c62c3503087c04bbd8ca778ca518ecc',0,'执行windy测试任务',1798183086773,1798184803560);
/*!40000 ALTER TABLE `pipeline_action_env_var` ENABLE KEYS */;
UNLOCK TABLES;

--
-- Table structure for table `pipeline_artifact`
--

DROP TABLE IF EXISTS `pipeline_artifact`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `pipeline_artifact` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `artifact_id` varchar(64) NOT NULL COMMENT '制品ID',
  `service_id` varchar(64) NOT NULL COMMENT '服务ID',
  `version` varchar(128) NOT NULL COMMENT '制品版本',
  `type` varchar(32) NOT NULL DEFAULT 'JAR' COMMENT '制品类型 JAR/IMAGE/DIST',
  `digest` varchar(128) DEFAULT NULL COMMENT 'SHA-256校验和',
  `size` bigint DEFAULT NULL COMMENT '文件大小(字节)',
  `repo_url` varchar(1024) DEFAULT NULL COMMENT '制品仓库地址',
  `file_path` varchar(1024) DEFAULT NULL COMMENT '制品存储路径',
  `image_name` varchar(512) DEFAULT NULL COMMENT '镜像名(IMAGE类型)',
  `commit_id` varchar(64) DEFAULT NULL COMMENT '来源提交ID',
  `commit_user` varchar(128) DEFAULT NULL COMMENT '来源提交人',
  `commit_message` varchar(512) DEFAULT NULL COMMENT '来源提交说明',
  `branch` varchar(128) DEFAULT NULL COMMENT '来源分支',
  `pipeline_id` varchar(64) DEFAULT NULL COMMENT '来源流水线ID',
  `pipeline_name` varchar(128) DEFAULT NULL COMMENT '来源流水线名称',
  `history_id` varchar(64) DEFAULT NULL COMMENT '来源执行记录ID',
  `change_id` varchar(64) DEFAULT NULL COMMENT '来源变更ID',
  `change_name` varchar(256) DEFAULT NULL COMMENT '变更名称快照',
  `relation_type` varchar(32) DEFAULT NULL COMMENT '关联需求类型',
  `relation_id` varchar(64) DEFAULT NULL COMMENT '关联需求/缺陷ID',
  `relation_name` varchar(256) DEFAULT NULL COMMENT '关联需求/缺陷名称快照',
  `status` int NOT NULL DEFAULT '1' COMMENT '状态 1可用 2构建中 3构建失败 4已废弃',
  `create_time` bigint NOT NULL COMMENT '创建时间',
  `update_time` bigint DEFAULT NULL COMMENT '更新时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_artifact_id` (`artifact_id`),
  KEY `idx_artifact_service` (`service_id`,`type`,`status`),
  KEY `idx_artifact_history` (`history_id`),
  KEY `idx_artifact_change` (`change_id`)
) ENGINE=InnoDB AUTO_INCREMENT=2134302431650373635 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='不可变制品';
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Dumping data for table `pipeline_artifact`
--

LOCK TABLES `pipeline_artifact` WRITE;
/*!40000 ALTER TABLE `pipeline_artifact` DISABLE KEYS */;
/*!40000 ALTER TABLE `pipeline_artifact` ENABLE KEYS */;
UNLOCK TABLES;

--
-- Table structure for table `pipeline_deployment`
--

DROP TABLE IF EXISTS `pipeline_deployment`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `pipeline_deployment` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `deployment_id` varchar(64) NOT NULL COMMENT '部署记录ID',
  `service_id` varchar(64) NOT NULL COMMENT '服务ID',
  `stage` varchar(16) NOT NULL COMMENT '部署环境 dev/staging/prod',
  `artifact_id` varchar(64) NOT NULL COMMENT '部署的制品ID',
  `artifact_version` varchar(128) NOT NULL COMMENT '制品版本',
  `artifact_type` varchar(32) DEFAULT NULL COMMENT '制品类型 JAR/IMAGE/DIST',
  `artifact_digest` varchar(128) DEFAULT NULL COMMENT '制品校验和',
  `status` int NOT NULL DEFAULT '1' COMMENT '状态 1已部署 2部署中 3部署失败 4已回滚',
  `deploy_time` bigint DEFAULT NULL COMMENT '部署时间',
  `operator` varchar(128) DEFAULT NULL COMMENT '操作人',
  `history_id` varchar(64) DEFAULT NULL COMMENT '部署流水线执行记录ID',
  `create_time` bigint NOT NULL COMMENT '创建时间',
  `update_time` bigint DEFAULT NULL COMMENT '更新时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_deployment_id` (`deployment_id`),
  KEY `idx_deployment_service_stage` (`service_id`,`stage`),
  KEY `idx_deployment_artifact` (`artifact_id`)
) ENGINE=InnoDB AUTO_INCREMENT=2134994721232990210 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='环境部署记录';
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Dumping data for table `pipeline_deployment`
--

LOCK TABLES `pipeline_deployment` WRITE;
/*!40000 ALTER TABLE `pipeline_deployment` DISABLE KEYS */;
INSERT INTO `pipeline_deployment` VALUES (2134958059081801730,'261b1bbbeb6243429df4198d79290bfd','db1734070f864206821a8b0ce3b6ccfe','staging','a1257d67bc4a4189a44c945ead7dec91','1.0.0-SNAPSHOT','JAR','sha256:f0230e6310fc3b31cc3b17920aae88653f1dd8ed900fb058b58505ffa9f3b4d9',3,1797848641541,'d595a3d55b4e47978dd25cb8acb3e753','70fb49a9e1db460ab75eca78c6bdf554',1797848641541,1797848641545),(2134960578507898881,'1b968df5874e46a0b304324890d0a38d','db1734070f864206821a8b0ce3b6ccfe','staging','a1257d67bc4a4189a44c945ead7dec91','1.0.0-SNAPSHOT','JAR','sha256:f0230e6310fc3b31cc3b17920aae88653f1dd8ed900fb058b58505ffa9f3b4d9',3,1797849242214,'d595a3d55b4e47978dd25cb8acb3e753','98e0305ebd27423eb82deb017ebc66cc',1797849242214,1797849242222),(2134960849912922114,'1f87a58d1ce84c4f8e09939fecb047bc','db1734070f864206821a8b0ce3b6ccfe','staging','a1257d67bc4a4189a44c945ead7dec91','1.0.0-SNAPSHOT','JAR','sha256:f0230e6310fc3b31cc3b17920aae88653f1dd8ed900fb058b58505ffa9f3b4d9',1,1797849306930,'d595a3d55b4e47978dd25cb8acb3e753','1cd393ee9f9c46e6bc12c8ee4d061116',1797849306930,1797849306930),(2134994721232990209,'335f96afc9d447a4aa80ad8c518b5b21','db1734070f864206821a8b0ce3b6ccfe','prod','a1257d67bc4a4189a44c945ead7dec91','1.0.0-SNAPSHOT','JAR','sha256:f0230e6310fc3b31cc3b17920aae88653f1dd8ed900fb058b58505ffa9f3b4d9',1,1797857382475,'d595a3d55b4e47978dd25cb8acb3e753','eaacb03e15e741e3a93b4ddbd9a4db01',1797857382475,1797857382483);
/*!40000 ALTER TABLE `pipeline_deployment` ENABLE KEYS */;
UNLOCK TABLES;

--
-- Table structure for table `pipeline_history`
--

DROP TABLE IF EXISTS `pipeline_history`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `pipeline_history` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `history_id` varchar(64) NOT NULL COMMENT '执行历史Id',
  `pipeline_id` varchar(100) NOT NULL COMMENT '流水线id',
  `service_id` varchar(64) DEFAULT NULL COMMENT '执行归属的服务ID，系统共享流水线按服务隔离历史',
  `scope` varchar(16) DEFAULT NULL COMMENT '流水线归属 system=全局默认 service=服务或应用专用',
  `stage` varchar(16) DEFAULT NULL COMMENT '适用阶段 dev/staging/prod，手工流水线为空',
  `pr_id` varchar(64) DEFAULT NULL COMMENT '关联PR记录Id',
  `pipeline_name` varchar(100) DEFAULT NULL COMMENT '流水线名称',
  `branch` varchar(100) NOT NULL COMMENT '流水线运行的分支',
  `config` varchar(256) DEFAULT '' COMMENT '流水线执行的配置',
  `pipeline_status` int NOT NULL COMMENT '流水线执行结果',
  `executor` varchar(50) DEFAULT NULL COMMENT '执行人',
  `commit_id` varchar(64) DEFAULT NULL COMMENT '运行分支的提交ID',
  `commit_user` varchar(128) DEFAULT NULL COMMENT '提交人',
  `commit_message` varchar(512) DEFAULT NULL COMMENT '提交说明',
  `artifact_id` varchar(64) DEFAULT NULL COMMENT '构建产出的制品ID',
  `artifact_version` varchar(128) DEFAULT NULL COMMENT '制品版本',
  `artifact_type` varchar(32) DEFAULT NULL COMMENT '制品类型 JAR/IMAGE/DIST',
  `artifact_digest` varchar(128) DEFAULT NULL COMMENT '制品校验和',
  `current_stage_id` varchar(64) DEFAULT NULL COMMENT '当前或最后执行的阶段ID',
  `stage_snapshot` text COMMENT '执行时的阶段拓扑快照',
  `start_time` bigint DEFAULT NULL COMMENT '运行开始时间',
  `end_time` bigint DEFAULT NULL COMMENT '运行结束时间',
  `duration` bigint DEFAULT NULL COMMENT '运行耗时(毫秒)',
  `trigger_type` int DEFAULT NULL COMMENT '触发来源 1手动 2代码提交 3定时 4重跑',
  `create_time` bigint NOT NULL COMMENT '创建时间',
  `update_time` bigint DEFAULT NULL COMMENT '更新时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_history_id` (`history_id`),
  KEY `idx_pipeline_id_create_time` (`pipeline_id`,`create_time`),
  KEY `idx_create_time` (`create_time`)
) ENGINE=InnoDB AUTO_INCREMENT=2135973984972152835 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='流水线执行历史';
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Dumping data for table `pipeline_history`
--

LOCK TABLES `pipeline_history` WRITE;
/*!40000 ALTER TABLE `pipeline_history` DISABLE KEYS */;
INSERT INTO `pipeline_history` VALUES (2135310623058022401,'47587a2a28594742a9264eea5aae5d99','42ae01b100a24c0eb5316e1adc44c18c','db1734070f864206821a8b0ce3b6ccfe','service','pr','c9fdc561c81e478c8a34213bc6bd23a8','windy-demo-PR发布流水线','develop_test','',2,'d595a3d55b4e47978dd25cb8acb3e753','','','',NULL,NULL,NULL,NULL,'f3a6e42cbdca4ab78f51a98fda71a009','[{\"stageId\":\"b738a7eb04f74c18abfb014c807373b4\",\"stageName\":\"阶段 1\",\"type\":0,\"sortOrder\":1,\"nodes\":[{\"nodeId\":\"f58303f91cf5423f9f25c363b5474570\",\"nodeName\":\"代码构建\",\"actionId\":\"62a0f23ab666417e9a7116d4e78a70a4\",\"parallel\":false}]},{\"stageId\":\"0da271e7b3d94a1f8c046d4fa9de50ed\",\"stageName\":\"部署\",\"type\":1,\"sortOrder\":3,\"nodes\":[{\"nodeId\":\"a85e17f223d54030ae60615349468227\",\"nodeName\":\"环境部署\",\"actionId\":\"24a60706af63443e9721b8653b67fb3a\",\"parallel\":false}]},{\"stageId\":\"ce47d7c831814da78d6744d2ff6d75a6\",\"stageName\":\"等待\",\"type\":2,\"sortOrder\":5,\"nodes\":[{\"nodeId\":\"cdf1a731e2fb4346a2b2ab8516ca0b6f\",\"nodeName\":\"等待执行\",\"actionId\":\"304d5182969945dda37bf974bc322c83\",\"parallel\":false}]},{\"stageId\":\"39665e2c15274176a5bd3c9ad3c06437\",\"stageName\":\"自动化\",\"type\":3,\"sortOrder\":7,\"nodes\":[{\"nodeId\":\"7a3cb86cc97943cc8a3dd3978b4c3add\",\"nodeName\":\"功能测试\",\"actionId\":\"08fd64be475c49c89daf872a540fe99e\",\"parallel\":false}]},{\"stageId\":\"f3a6e42cbdca4ab78f51a98fda71a009\",\"stageName\":\"PR 审核\",\"type\":4,\"sortOrder\":9,\"nodes\":[{\"nodeId\":\"b923e41340b44590a4c2f1d08527cc77\",\"nodeName\":\"PR审核\",\"actionId\":\"a1b2c3d4e5f64789a0b1c2d3e4f5b601\",\"parallel\":true}]},{\"stageId\":\"1cff6f59ef2242819c572406c7f833db\",\"stageName\":\"代码何如\",\"type\":5,\"sortOrder\":11,\"nodes\":[{\"nodeId\":\"d70dfeaa23ae4901aa3b4934d184cbcf\",\"nodeName\":\"合并PR\",\"actionId\":\"a1b2c3d4e5f64789a0b1c2d3e4f5b602\",\"parallel\":false}]}]',1797932699344,1797932700807,1463,6,1797932699345,1797932700807),(2135318720040255490,'2416e1bee6e7442ca8475086fdedeb90','42ae01b100a24c0eb5316e1adc44c18c','db1734070f864206821a8b0ce3b6ccfe','service','pr','c9fdc561c81e478c8a34213bc6bd23a8','windy-demo-PR发布流水线','develop_test','',2,'d595a3d55b4e47978dd25cb8acb3e753','','','',NULL,NULL,NULL,NULL,'b738a7eb04f74c18abfb014c807373b4','[{\"stageId\":\"b738a7eb04f74c18abfb014c807373b4\",\"stageName\":\"阶段 1\",\"type\":0,\"sortOrder\":1,\"nodes\":[{\"nodeId\":\"f58303f91cf5423f9f25c363b5474570\",\"nodeName\":\"代码构建\",\"actionId\":\"62a0f23ab666417e9a7116d4e78a70a4\",\"parallel\":false}]},{\"stageId\":\"0da271e7b3d94a1f8c046d4fa9de50ed\",\"stageName\":\"部署\",\"type\":1,\"sortOrder\":3,\"nodes\":[{\"nodeId\":\"a85e17f223d54030ae60615349468227\",\"nodeName\":\"环境部署\",\"actionId\":\"24a60706af63443e9721b8653b67fb3a\",\"parallel\":false}]},{\"stageId\":\"ce47d7c831814da78d6744d2ff6d75a6\",\"stageName\":\"等待\",\"type\":2,\"sortOrder\":5,\"nodes\":[{\"nodeId\":\"cdf1a731e2fb4346a2b2ab8516ca0b6f\",\"nodeName\":\"等待执行\",\"actionId\":\"304d5182969945dda37bf974bc322c83\",\"parallel\":false}]},{\"stageId\":\"39665e2c15274176a5bd3c9ad3c06437\",\"stageName\":\"自动化\",\"type\":3,\"sortOrder\":7,\"nodes\":[{\"nodeId\":\"7a3cb86cc97943cc8a3dd3978b4c3add\",\"nodeName\":\"功能测试\",\"actionId\":\"08fd64be475c49c89daf872a540fe99e\",\"parallel\":false}]},{\"stageId\":\"f3a6e42cbdca4ab78f51a98fda71a009\",\"stageName\":\"PR 审核\",\"type\":4,\"sortOrder\":9,\"nodes\":[{\"nodeId\":\"b923e41340b44590a4c2f1d08527cc77\",\"nodeName\":\"PR审核\",\"actionId\":\"a1b2c3d4e5f64789a0b1c2d3e4f5b601\",\"parallel\":true}]},{\"stageId\":\"1cff6f59ef2242819c572406c7f833db\",\"stageName\":\"代码何如\",\"type\":5,\"sortOrder\":11,\"nodes\":[{\"nodeId\":\"d70dfeaa23ae4901aa3b4934d184cbcf\",\"nodeName\":\"合并PR\",\"actionId\":\"a1b2c3d4e5f64789a0b1c2d3e4f5b602\",\"parallel\":false}]}]',1797934629809,1797934629901,92,6,1797934629817,1797934629901),(2135319023783362562,'e62d4af998da42b3bd88899d2e53ea94','42ae01b100a24c0eb5316e1adc44c18c','db1734070f864206821a8b0ce3b6ccfe','service','pr','c9fdc561c81e478c8a34213bc6bd23a8','windy-demo-PR发布流水线','develop_test','',2,'d595a3d55b4e47978dd25cb8acb3e753','','','',NULL,NULL,NULL,NULL,'0da271e7b3d94a1f8c046d4fa9de50ed','[{\"stageId\":\"b738a7eb04f74c18abfb014c807373b4\",\"stageName\":\"阶段 1\",\"type\":0,\"sortOrder\":1,\"nodes\":[{\"nodeId\":\"f58303f91cf5423f9f25c363b5474570\",\"nodeName\":\"代码构建\",\"actionId\":\"62a0f23ab666417e9a7116d4e78a70a4\",\"parallel\":false}]},{\"stageId\":\"0da271e7b3d94a1f8c046d4fa9de50ed\",\"stageName\":\"部署\",\"type\":1,\"sortOrder\":3,\"nodes\":[{\"nodeId\":\"a85e17f223d54030ae60615349468227\",\"nodeName\":\"环境部署\",\"actionId\":\"24a60706af63443e9721b8653b67fb3a\",\"parallel\":false}]},{\"stageId\":\"ce47d7c831814da78d6744d2ff6d75a6\",\"stageName\":\"等待\",\"type\":2,\"sortOrder\":5,\"nodes\":[{\"nodeId\":\"cdf1a731e2fb4346a2b2ab8516ca0b6f\",\"nodeName\":\"等待执行\",\"actionId\":\"304d5182969945dda37bf974bc322c83\",\"parallel\":false}]},{\"stageId\":\"39665e2c15274176a5bd3c9ad3c06437\",\"stageName\":\"自动化\",\"type\":3,\"sortOrder\":7,\"nodes\":[{\"nodeId\":\"7a3cb86cc97943cc8a3dd3978b4c3add\",\"nodeName\":\"功能测试\",\"actionId\":\"08fd64be475c49c89daf872a540fe99e\",\"parallel\":false}]},{\"stageId\":\"f3a6e42cbdca4ab78f51a98fda71a009\",\"stageName\":\"PR 审核\",\"type\":4,\"sortOrder\":9,\"nodes\":[{\"nodeId\":\"b923e41340b44590a4c2f1d08527cc77\",\"nodeName\":\"PR审核\",\"actionId\":\"a1b2c3d4e5f64789a0b1c2d3e4f5b601\",\"parallel\":true}]},{\"stageId\":\"1cff6f59ef2242819c572406c7f833db\",\"stageName\":\"代码何如\",\"type\":5,\"sortOrder\":11,\"nodes\":[{\"nodeId\":\"d70dfeaa23ae4901aa3b4934d184cbcf\",\"nodeName\":\"合并PR\",\"actionId\":\"a1b2c3d4e5f64789a0b1c2d3e4f5b602\",\"parallel\":false}]}]',1797934702235,1797934707286,5051,6,1797934702235,1797934707286),(2135319545684783105,'a27b6aff1e244fc09b9cf7223b00fc1e','42ae01b100a24c0eb5316e1adc44c18c','db1734070f864206821a8b0ce3b6ccfe','service','pr','c9fdc561c81e478c8a34213bc6bd23a8','windy-demo-PR发布流水线','develop_test','',2,'d595a3d55b4e47978dd25cb8acb3e753','','','',NULL,NULL,NULL,NULL,'0da271e7b3d94a1f8c046d4fa9de50ed','[{\"stageId\":\"b738a7eb04f74c18abfb014c807373b4\",\"stageName\":\"阶段 1\",\"type\":0,\"sortOrder\":1,\"nodes\":[{\"nodeId\":\"f58303f91cf5423f9f25c363b5474570\",\"nodeName\":\"代码构建\",\"actionId\":\"62a0f23ab666417e9a7116d4e78a70a4\",\"parallel\":false}]},{\"stageId\":\"0da271e7b3d94a1f8c046d4fa9de50ed\",\"stageName\":\"部署\",\"type\":1,\"sortOrder\":3,\"nodes\":[{\"nodeId\":\"a85e17f223d54030ae60615349468227\",\"nodeName\":\"环境部署\",\"actionId\":\"24a60706af63443e9721b8653b67fb3a\",\"parallel\":false}]},{\"stageId\":\"ce47d7c831814da78d6744d2ff6d75a6\",\"stageName\":\"等待\",\"type\":2,\"sortOrder\":5,\"nodes\":[{\"nodeId\":\"cdf1a731e2fb4346a2b2ab8516ca0b6f\",\"nodeName\":\"等待执行\",\"actionId\":\"304d5182969945dda37bf974bc322c83\",\"parallel\":false}]},{\"stageId\":\"39665e2c15274176a5bd3c9ad3c06437\",\"stageName\":\"自动化\",\"type\":3,\"sortOrder\":7,\"nodes\":[{\"nodeId\":\"7a3cb86cc97943cc8a3dd3978b4c3add\",\"nodeName\":\"功能测试\",\"actionId\":\"08fd64be475c49c89daf872a540fe99e\",\"parallel\":false}]},{\"stageId\":\"f3a6e42cbdca4ab78f51a98fda71a009\",\"stageName\":\"PR 审核\",\"type\":4,\"sortOrder\":9,\"nodes\":[{\"nodeId\":\"b923e41340b44590a4c2f1d08527cc77\",\"nodeName\":\"PR审核\",\"actionId\":\"a1b2c3d4e5f64789a0b1c2d3e4f5b601\",\"parallel\":true}]},{\"stageId\":\"1cff6f59ef2242819c572406c7f833db\",\"stageName\":\"代码何如\",\"type\":5,\"sortOrder\":11,\"nodes\":[{\"nodeId\":\"d70dfeaa23ae4901aa3b4934d184cbcf\",\"nodeName\":\"合并PR\",\"actionId\":\"a1b2c3d4e5f64789a0b1c2d3e4f5b602\",\"parallel\":false}]}]',1797934826659,1797934831954,5295,6,1797934826666,1797934831954),(2135319953652150274,'aaa7128a2f074c41990291edd691b0a7','42ae01b100a24c0eb5316e1adc44c18c','db1734070f864206821a8b0ce3b6ccfe','service','pr','c9fdc561c81e478c8a34213bc6bd23a8','windy-demo-PR发布流水线','develop_test','',2,'d595a3d55b4e47978dd25cb8acb3e753','','','',NULL,NULL,NULL,NULL,'0da271e7b3d94a1f8c046d4fa9de50ed','[{\"stageId\":\"b738a7eb04f74c18abfb014c807373b4\",\"stageName\":\"阶段 1\",\"type\":0,\"sortOrder\":1,\"nodes\":[{\"nodeId\":\"f58303f91cf5423f9f25c363b5474570\",\"nodeName\":\"代码构建\",\"actionId\":\"62a0f23ab666417e9a7116d4e78a70a4\",\"parallel\":false}]},{\"stageId\":\"0da271e7b3d94a1f8c046d4fa9de50ed\",\"stageName\":\"部署\",\"type\":1,\"sortOrder\":3,\"nodes\":[{\"nodeId\":\"a85e17f223d54030ae60615349468227\",\"nodeName\":\"环境部署\",\"actionId\":\"24a60706af63443e9721b8653b67fb3a\",\"parallel\":false}]},{\"stageId\":\"ce47d7c831814da78d6744d2ff6d75a6\",\"stageName\":\"等待\",\"type\":2,\"sortOrder\":5,\"nodes\":[{\"nodeId\":\"cdf1a731e2fb4346a2b2ab8516ca0b6f\",\"nodeName\":\"等待执行\",\"actionId\":\"304d5182969945dda37bf974bc322c83\",\"parallel\":false}]},{\"stageId\":\"39665e2c15274176a5bd3c9ad3c06437\",\"stageName\":\"自动化\",\"type\":3,\"sortOrder\":7,\"nodes\":[{\"nodeId\":\"7a3cb86cc97943cc8a3dd3978b4c3add\",\"nodeName\":\"功能测试\",\"actionId\":\"08fd64be475c49c89daf872a540fe99e\",\"parallel\":false}]},{\"stageId\":\"f3a6e42cbdca4ab78f51a98fda71a009\",\"stageName\":\"PR 审核\",\"type\":4,\"sortOrder\":9,\"nodes\":[{\"nodeId\":\"b923e41340b44590a4c2f1d08527cc77\",\"nodeName\":\"PR审核\",\"actionId\":\"a1b2c3d4e5f64789a0b1c2d3e4f5b601\",\"parallel\":true}]},{\"stageId\":\"1cff6f59ef2242819c572406c7f833db\",\"stageName\":\"代码何如\",\"type\":5,\"sortOrder\":11,\"nodes\":[{\"nodeId\":\"d70dfeaa23ae4901aa3b4934d184cbcf\",\"nodeName\":\"合并PR\",\"actionId\":\"a1b2c3d4e5f64789a0b1c2d3e4f5b602\",\"parallel\":false}]}]',1797934923934,1797934939095,15161,6,1797934923934,1797934939095),(2135621394967130114,'3346641d61a240e3906c6e1cc8aec4d5','42ae01b100a24c0eb5316e1adc44c18c','db1734070f864206821a8b0ce3b6ccfe','service','pr','c9fdc561c81e478c8a34213bc6bd23a8','windy-demo-PR发布流水线','develop_test','',2,'d595a3d55b4e47978dd25cb8acb3e753','','','',NULL,NULL,NULL,NULL,'39665e2c15274176a5bd3c9ad3c06437','[{\"stageId\":\"b738a7eb04f74c18abfb014c807373b4\",\"stageName\":\"阶段 1\",\"type\":0,\"sortOrder\":1,\"nodes\":[{\"nodeId\":\"f58303f91cf5423f9f25c363b5474570\",\"nodeName\":\"代码构建\",\"actionId\":\"62a0f23ab666417e9a7116d4e78a70a4\",\"parallel\":false}]},{\"stageId\":\"0da271e7b3d94a1f8c046d4fa9de50ed\",\"stageName\":\"部署\",\"type\":1,\"sortOrder\":3,\"nodes\":[{\"nodeId\":\"a85e17f223d54030ae60615349468227\",\"nodeName\":\"环境部署\",\"actionId\":\"24a60706af63443e9721b8653b67fb3a\",\"parallel\":false}]},{\"stageId\":\"ce47d7c831814da78d6744d2ff6d75a6\",\"stageName\":\"等待\",\"type\":2,\"sortOrder\":5,\"nodes\":[{\"nodeId\":\"cdf1a731e2fb4346a2b2ab8516ca0b6f\",\"nodeName\":\"等待执行\",\"actionId\":\"304d5182969945dda37bf974bc322c83\",\"parallel\":false}]},{\"stageId\":\"39665e2c15274176a5bd3c9ad3c06437\",\"stageName\":\"自动化\",\"type\":3,\"sortOrder\":7,\"nodes\":[{\"nodeId\":\"7a3cb86cc97943cc8a3dd3978b4c3add\",\"nodeName\":\"功能测试\",\"actionId\":\"08fd64be475c49c89daf872a540fe99e\",\"parallel\":false}]},{\"stageId\":\"f3a6e42cbdca4ab78f51a98fda71a009\",\"stageName\":\"PR 审核\",\"type\":4,\"sortOrder\":9,\"nodes\":[{\"nodeId\":\"b923e41340b44590a4c2f1d08527cc77\",\"nodeName\":\"PR审核\",\"actionId\":\"a1b2c3d4e5f64789a0b1c2d3e4f5b601\",\"parallel\":true}]},{\"stageId\":\"1cff6f59ef2242819c572406c7f833db\",\"stageName\":\"代码何如\",\"type\":5,\"sortOrder\":11,\"nodes\":[{\"nodeId\":\"d70dfeaa23ae4901aa3b4934d184cbcf\",\"nodeName\":\"合并PR\",\"actionId\":\"a1b2c3d4e5f64789a0b1c2d3e4f5b602\",\"parallel\":false}]}]',1798006793143,1798007106781,313638,6,1798006793143,1798007106781);
/*!40000 ALTER TABLE `pipeline_history` ENABLE KEYS */;
UNLOCK TABLES;

--
-- Table structure for table `pipeline_node`
--

DROP TABLE IF EXISTS `pipeline_node`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `pipeline_node` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `node_id` varchar(64) NOT NULL COMMENT 'nodeId',
  `stage_id` varchar(64) NOT NULL COMMENT '阶段Id',
  `pipeline_id` varchar(64) NOT NULL COMMENT '流水线Id',
  `node_name` varchar(100) NOT NULL COMMENT '节点名称',
  `type` int DEFAULT NULL COMMENT '节点类型',
  `config` varchar(1000) DEFAULT NULL COMMENT '节点配置',
  `create_time` bigint NOT NULL COMMENT '创建时间',
  `update_time` bigint NOT NULL COMMENT '修改时间',
  `sort_order` int DEFAULT NULL COMMENT '排序',
  `parallel` tinyint(1) NOT NULL DEFAULT '0' COMMENT '是否并行执行 0否 1是',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_node_id` (`node_id`),
  KEY `idx_pipeline_id` (`pipeline_id`)
) ENGINE=InnoDB AUTO_INCREMENT=2135993921371459586 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Dumping data for table `pipeline_node`
--

LOCK TABLES `pipeline_node` WRITE;
/*!40000 ALTER TABLE `pipeline_node` DISABLE KEYS */;
INSERT INTO `pipeline_node` VALUES (1926164053739196417,'f618079d09de45b6b38158007a58ec6a','b62e3c5459aa44e899d548b93ba3f853','e9750851db224383b49a0952d8bf1245','代码构建',1,'{\"actionId\":\"62a0f23ab666417e9a7116d4e78a70a4\",\"compareInfo\":[{\"compareKey\":\"status\",\"description\":\"构建状态\",\"operator\":\"=\",\"showCompare\":false,\"value\":\"1\",\"valueType\":\"Integer\"}],\"paramList\":{\"pomPath\":\"pom.xml\"}}',1748068271479,1748068271479,3,0),(1926191554700111873,'b2171631b61f44aca0c59f46662fb5f4','f1dfecc3dd5444abb72b59773be1b9de','4dd645438ba6496590be022af87e662b','代码构建',1,'{\"actionId\":\"62a0f23ab666417e9a7116d4e78a70a4\",\"compareInfo\":[{\"compareKey\":\"status\",\"description\":\"构建状态\",\"operator\":\"=\",\"showCompare\":false,\"value\":\"1\",\"valueType\":\"Integer\"}],\"paramList\":{\"pomPath\":\"pom.xml\"}}',1748074828216,1748074828216,3,0),(1926191554763026435,'6f735ca315e04ba88e5ce07592258609','b5bd718a91234ed19bca6dcb3e58bc2f','4dd645438ba6496590be022af87e662b','环境部署',11,'{\"actionId\":\"24a60706af63443e9721b8653b67fb3a\",\"compareInfo\":[],\"paramList\":{\"envId\":\"\"}}',1748074828228,1748074828228,5,0),(1926191554830135297,'768e9f4a041a4b858cbf7a7515af8e1b','2bb242e5503d4c0699d54b1c5215d466','4dd645438ba6496590be022af87e662b','功能测试',111,'{\"actionId\":\"08fd64be475c49c89daf872a540fe99e\",\"compareInfo\":[{\"compareKey\":\"percent\",\"description\":\"执行成功率\",\"operator\":\">=\",\"showCompare\":true,\"value\":\"90\",\"valueType\":\"Integer\"}],\"paramList\":{\"taskId\":\"\"}}',1748074828237,1748074828237,7,0),(2133579807893278723,'faec3da268e04bcb8b8d742cd61bd979','8b829731421047788c58a86a2ef44b03','112cbd671bba4d2398c9a19bf4e745a3','代码构建',0,'{\"actionId\":\"62a0f23ab666417e9a7116d4e78a70a4\",\"paramList\":{\"pomPath\":\"pom.xml\"},\"compareInfo\":[{\"compareKey\":\"status\",\"description\":\"构建状态\",\"operator\":\"=\",\"valueType\":\"integer\",\"value\":\"1\",\"showCompare\":false}]}',1797520040854,1797768077109,2,0),(2134617907932696578,'005d964dbe0b4952b6dd8b56140442d8','4f3ef670e3f6446db003acd54ab2f3eb','112cbd671bba4d2398c9a19bf4e745a3','环境部署',1,'{\"actionId\":\"24a60706af63443e9721b8653b67fb3a\",\"paramList\":{\"envId\":\"1d2f6a32872b42688dddb6f6cbd29b6b\"},\"compareInfo\":[]}',1797767543192,1797768077111,4,0),(2134863284694507521,'a1fc5ddbfdd344fd82dc74142f741d46','1e58c34e535840c8ae9b140b3e1e7574','c3d55d4863a0456592b56d2a2b10c7cd','环境部署',0,'{\"actionId\":\"24a60706af63443e9721b8653b67fb3a\",\"paramList\":{},\"compareInfo\":[]}',1797826045569,1797826045569,2,0),(2134863284698701826,'90e087bcc3104fe1ac1adbdba80bb3ed','d82da88738904f22ad1fa35e8970b129','c3d55d4863a0456592b56d2a2b10c7cd','功能测试',1,'{\"actionId\":\"08fd64be475c49c89daf872a540fe99e\",\"paramList\":{},\"compareInfo\":[{\"compareKey\":\"percent\",\"description\":\"执行成功率\",\"operator\":\">=\",\"valueType\":\"integer\",\"value\":\"90\",\"showCompare\":true}]}',1797826045570,1797826045570,4,0),(2134952478309724162,'b107452f5ded405992e5a777706484bf','ee41c0b09d02422a958916e52e1773d0','bbeea5c540e54e978138640893ccd242','环境部署',0,'{\"actionId\":\"24a60706af63443e9721b8653b67fb3a\",\"paramList\":{\"envId\":\"1d2f6a32872b42688dddb6f6cbd29b6b\"},\"compareInfo\":[]}',1797847310984,1797847825160,2,0),(2134952478313918466,'f410d8cedfb749999762b494e8f13b43','e9b5d6115e7b497db4ec3b8845a96941','bbeea5c540e54e978138640893ccd242','功能测试',1,'{\"actionId\":\"08fd64be475c49c89daf872a540fe99e\",\"paramList\":{\"taskId\":\"ef4a89276f4c480490c6a5b727bdde2b\"},\"compareInfo\":[{\"compareKey\":\"percent\",\"description\":\"执行成功率\",\"operator\":\">=\",\"valueType\":\"integer\",\"value\":\"90\",\"showCompare\":true}]}',1797847310985,1797847825162,4,0),(2134994471911010306,'4e4f2b9e4c594d7e92dfad014c19339b','c82f77a736bc46b388e76f65989a99f6','85388d6e790546098860b09c5dd2b960','环境部署',0,'{\"actionId\":\"24a60706af63443e9721b8653b67fb3a\",\"paramList\":{\"envId\":\"1d2f6a32872b42688dddb6f6cbd29b6b\"},\"compareInfo\":[]}',1797857323039,1798095610356,2,0),(2135294986113859585,'f58303f91cf5423f9f25c363b5474570','b738a7eb04f74c18abfb014c807373b4','42ae01b100a24c0eb5316e1adc44c18c','代码构建',0,'{\"actionId\":\"62a0f23ab666417e9a7116d4e78a70a4\",\"paramList\":{\"pomPath\":\"pom.xml\"},\"compareInfo\":[{\"compareKey\":\"status\",\"description\":\"构建状态\",\"operator\":\"=\",\"valueType\":\"integer\",\"value\":\"1\",\"showCompare\":false}]}',1797928971208,1797928971208,2,0),(2135294986118053890,'a85e17f223d54030ae60615349468227','0da271e7b3d94a1f8c046d4fa9de50ed','42ae01b100a24c0eb5316e1adc44c18c','环境部署',1,'{\"actionId\":\"24a60706af63443e9721b8653b67fb3a\",\"paramList\":{\"envId\":\"1d2f6a32872b42688dddb6f6cbd29b6b\"},\"compareInfo\":[]}',1797928971209,1797935000000,4,0),(2135294986118053892,'cdf1a731e2fb4346a2b2ab8516ca0b6f','ce47d7c831814da78d6744d2ff6d75a6','42ae01b100a24c0eb5316e1adc44c18c','等待执行',2,'{\"actionId\":\"304d5182969945dda37bf974bc322c83\",\"paramList\":{\"waitTime\":\"300\"},\"compareInfo\":[]}',1797928971210,1797928971210,6,0),(2135294986122248194,'7a3cb86cc97943cc8a3dd3978b4c3add','39665e2c15274176a5bd3c9ad3c06437','42ae01b100a24c0eb5316e1adc44c18c','功能测试',3,'{\"actionId\":\"08fd64be475c49c89daf872a540fe99e\",\"paramList\":{},\"compareInfo\":[{\"compareKey\":\"percent\",\"description\":\"执行成功率\",\"operator\":\">=\",\"valueType\":\"integer\",\"value\":\"90\",\"showCompare\":true}]}',1797928971210,1797928971210,8,0),(2135294986122248196,'b923e41340b44590a4c2f1d08527cc77','f3a6e42cbdca4ab78f51a98fda71a009','42ae01b100a24c0eb5316e1adc44c18c','PR审核',4,'{\"actionId\":\"a1b2c3d4e5f64789a0b1c2d3e4f5b601\",\"paramList\":{},\"compareInfo\":[]}',1797928971211,1797928971211,10,1),(2135294986130636801,'d70dfeaa23ae4901aa3b4934d184cbcf','1cff6f59ef2242819c572406c7f833db','42ae01b100a24c0eb5316e1adc44c18c','合并PR',5,'{\"actionId\":\"a1b2c3d4e5f64789a0b1c2d3e4f5b602\",\"paramList\":{},\"compareInfo\":[]}',1797928971212,1797928971212,12,0),(2135993921367265281,'67d75ad46f0b4d3399ff5e2b29520f99','402b49bd5d9b4c2ab379dc4d55ea1b9c','85388d6e790546098860b09c5dd2b960','PR审核',1,'{\"actionId\":\"a1b2c3d4e5f64789a0b1c2d3e4f5b601\",\"paramList\":{},\"compareInfo\":[]}',1798095610358,1798095610358,4,0),(2135993921371459585,'65c8baee578d48c0ad0cc9c39d4c9a58','db94b9776e1349d2a092d9f1f0c1230b','85388d6e790546098860b09c5dd2b960','合并PR',2,'{\"actionId\":\"a1b2c3d4e5f64789a0b1c2d3e4f5b602\",\"paramList\":{},\"compareInfo\":[]}',1798095610359,1798095610359,6,0);
/*!40000 ALTER TABLE `pipeline_node` ENABLE KEYS */;
UNLOCK TABLES;

--
-- Table structure for table `pipeline_pr`
--

DROP TABLE IF EXISTS `pipeline_pr`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `pipeline_pr` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `pr_id` varchar(64) NOT NULL COMMENT 'Windy PR记录ID',
  `service_id` varchar(64) NOT NULL COMMENT '服务ID',
  `change_id` varchar(64) DEFAULT NULL COMMENT '关联代码变更ID',
  `platform` varchar(32) NOT NULL DEFAULT '' COMMENT 'Git平台 github/gitlab/gitea',
  `repo_full_name` varchar(255) NOT NULL DEFAULT '' COMMENT '仓库完整名称',
  `pr_number` int NOT NULL DEFAULT '0' COMMENT 'Git平台PR编号',
  `title` varchar(512) DEFAULT NULL COMMENT 'PR标题',
  `description` text COMMENT 'PR描述',
  `source_branch` varchar(255) NOT NULL DEFAULT '' COMMENT '源分支',
  `target_branch` varchar(255) NOT NULL DEFAULT '' COMMENT '目标分支',
  `author` varchar(128) DEFAULT NULL COMMENT 'PR创建人(平台账号)',
  `pr_url` varchar(512) DEFAULT NULL COMMENT 'PR在Git平台的地址',
  `state` varchar(32) NOT NULL DEFAULT 'OPEN' COMMENT 'PR状态 OPEN/MERGED/CLOSED',
  `review_status` varchar(32) NOT NULL DEFAULT 'PENDING' COMMENT 'CR审核状态 PENDING/APPROVED/CHANGES_REQUESTED',
  `required_cr_count` int NOT NULL DEFAULT '1' COMMENT '要求CR人数',
  `approved_count` int NOT NULL DEFAULT '0' COMMENT '已通过CR人数',
  `approvers` varchar(1000) DEFAULT NULL COMMENT '已通过CR的审核人列表',
  `head_sha` varchar(64) DEFAULT NULL COMMENT '源分支最新提交SHA',
  `merge_commit_sha` varchar(64) DEFAULT NULL COMMENT '合并提交SHA',
  `draft` tinyint(1) NOT NULL DEFAULT '0' COMMENT '是否草稿PR',
  `create_tag` tinyint(1) NOT NULL DEFAULT '0' COMMENT '合并后创建tag',
  `delete_source_branch` tinyint(1) NOT NULL DEFAULT '0' COMMENT '合并后删除源分支',
  `tag_name` varchar(255) DEFAULT NULL COMMENT '合并后创建的tag名称',
  `pipeline_id` varchar(64) DEFAULT NULL COMMENT 'PR发布流水线ID',
  `pipeline_history_id` varchar(64) DEFAULT NULL COMMENT '当前关联的PR流水线执行历史ID',
  `last_operator` varchar(128) DEFAULT NULL COMMENT '最近一次Git操作人',
  `last_action` varchar(64) DEFAULT NULL COMMENT '最近一次Git动作',
  `last_message` varchar(1024) DEFAULT NULL COMMENT '最近一次操作说明',
  `last_action_time` bigint DEFAULT NULL COMMENT '最近一次Git操作时间',
  `merged_by` varchar(128) DEFAULT NULL COMMENT '合并人',
  `merged_time` bigint DEFAULT NULL COMMENT '合并时间',
  `closed_by` varchar(128) DEFAULT NULL COMMENT '关闭人',
  `closed_time` bigint DEFAULT NULL COMMENT '关闭时间',
  `last_sync_time` bigint DEFAULT NULL COMMENT '最近一次同步Git状态时间',
  `create_user` varchar(64) DEFAULT NULL COMMENT '创建人ID',
  `create_time` bigint NOT NULL COMMENT '创建时间戳(毫秒)',
  `update_time` bigint DEFAULT NULL COMMENT '更新时间戳(毫秒)',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_pr_id` (`pr_id`),
  UNIQUE KEY `uk_pr_repo_number` (`platform`,`repo_full_name`,`pr_number`),
  KEY `idx_pr_service_state` (`service_id`,`state`),
  KEY `idx_pr_source_branch` (`service_id`,`source_branch`),
  KEY `idx_pr_history` (`pipeline_history_id`),
  KEY `idx_pr_pipeline` (`pipeline_id`),
  KEY `idx_pr_change` (`change_id`)
) ENGINE=InnoDB AUTO_INCREMENT=2135295078430490627 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='PR发布记录';
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Dumping data for table `pipeline_pr`
--

LOCK TABLES `pipeline_pr` WRITE;
/*!40000 ALTER TABLE `pipeline_pr` DISABLE KEYS */;
INSERT INTO `pipeline_pr` VALUES (2135295078430490626,'c9fdc561c81e478c8a34213bc6bd23a8','db1734070f864206821a8b0ce3b6ccfe','1b6d6a04b2e3440c9dc0488ca5afccd0','github','languyue/windy-demo',1,'测试变更分支','## 变更说明\n-\n\n## 关联需求/缺陷\n- 需求：5555它555555（#404852add79c427f8a83e2178ce28b64）','develop_test','main','languyue','https://github.com/languyue/windy-demo/pull/1','CLOSED','PENDING',2,0,'','369fffa599e14c33f6866f2c75517cdfd07a866f','461116f4ff0c33d322bd794508aa3a05b4d32a78',0,0,0,NULL,'42ae01b100a24c0eb5316e1adc44c18c','3346641d61a240e3906c6e1cc8aec4d5','d595a3d55b4e47978dd25cb8acb3e753','SYNC','等待CR审核：已通过CR 0/2',1798006792919,NULL,NULL,NULL,1798106950000,1798170061588,'d595a3d55b4e47978dd25cb8acb3e753',1797928993215,1798170061588);
/*!40000 ALTER TABLE `pipeline_pr` ENABLE KEYS */;
UNLOCK TABLES;

--
-- Table structure for table `pipeline_service_binding`
--

DROP TABLE IF EXISTS `pipeline_service_binding`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `pipeline_service_binding` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `service_id` varchar(64) NOT NULL COMMENT '服务ID',
  `stage` varchar(16) NOT NULL COMMENT 'dev/staging/prod',
  `pipeline_id` varchar(64) NOT NULL DEFAULT '' COMMENT '该阶段使用的流水线，预发/生产为空表示跟随全局默认流水线',
  `node_params` longtext COMMENT '节点参数覆盖JSON',
  `create_time` bigint DEFAULT NULL COMMENT '创建时间',
  `update_time` bigint DEFAULT NULL COMMENT '更新时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_service_stage` (`service_id`,`stage`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='服务阶段流水线绑定';
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Dumping data for table `pipeline_service_binding`
--

LOCK TABLES `pipeline_service_binding` WRITE;
/*!40000 ALTER TABLE `pipeline_service_binding` DISABLE KEYS */;
/*!40000 ALTER TABLE `pipeline_service_binding` ENABLE KEYS */;
UNLOCK TABLES;

--
-- Table structure for table `pipeline_stage`
--

DROP TABLE IF EXISTS `pipeline_stage`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `pipeline_stage` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `stage_id` varchar(64) DEFAULT NULL COMMENT '阶段Id',
  `pipeline_id` varchar(64) NOT NULL COMMENT '流水线Id',
  `config_id` varchar(100) DEFAULT NULL COMMENT '关联的配置Id',
  `stage_name` varchar(100) NOT NULL COMMENT '阶段名称',
  `type` int DEFAULT '1' COMMENT '阶段类型',
  `create_time` bigint NOT NULL COMMENT '创建时间',
  `update_time` bigint NOT NULL COMMENT '修改时间',
  `sort_order` int DEFAULT NULL COMMENT '排序',
  PRIMARY KEY (`id`),
  KEY `idx_pipeline_id_type` (`pipeline_id`,`type`),
  KEY `idx_stage_id` (`stage_id`)
) ENGINE=InnoDB AUTO_INCREMENT=2135294986126442499 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Dumping data for table `pipeline_stage`
--

LOCK TABLES `pipeline_stage` WRITE;
/*!40000 ALTER TABLE `pipeline_stage` DISABLE KEYS */;
INSERT INTO `pipeline_stage` VALUES (1926164053609172994,'51bc56bedcf844359b087ea95535696a','e9750851db224383b49a0952d8bf1245',NULL,'开始',0,1748068271434,1748068271434,1),(1926164053609172995,'b62e3c5459aa44e899d548b93ba3f853','e9750851db224383b49a0952d8bf1245','07db7de5f7df4b7fa570ef9b14af24e9','代码构建',1,1748068271448,1748068271448,2),(1926164053806305281,'6df0715b03084be5a466ff730451b662','e9750851db224383b49a0952d8bf1245',NULL,'结束',11,1748068271486,1748068271486,4),(1926191554570088450,'086139b2834c47068031ec8ab84ff756','4dd645438ba6496590be022af87e662b',NULL,'开始',0,1748074828183,1748074828183,1),(1926191554570088451,'f1dfecc3dd5444abb72b59773be1b9de','4dd645438ba6496590be022af87e662b','07db7de5f7df4b7fa570ef9b14af24e9','构建代码',1,1748074828189,1748074828189,2),(1926191554763026434,'b5bd718a91234ed19bca6dcb3e58bc2f','4dd645438ba6496590be022af87e662b','3dcd3dc023234abc8892001426d1d3ec','部署代码到环境',11,1748074828222,1748074828222,4),(1926191554763026436,'2bb242e5503d4c0699d54b1c5215d466','4dd645438ba6496590be022af87e662b','ce78243933964da78c09c9122c043053','自动化测试用例执行',111,1748074828232,1748074828232,6),(1926191554830135298,'a8cb0368a73242f1a2859efb8e3669b6','4dd645438ba6496590be022af87e662b',NULL,'结束',1111,1748074828241,1748074828241,8),(2133579807893278722,'8b829731421047788c58a86a2ef44b03','112cbd671bba4d2398c9a19bf4e745a3','07db7de5f7df4b7fa570ef9b14af24e9','构建',0,1797520040854,1797768077108,1),(2134296295752658945,'4f3ef670e3f6446db003acd54ab2f3eb','112cbd671bba4d2398c9a19bf4e745a3','3dcd3dc023234abc8892001426d1d3ec','环境部署',1,1797690864873,1797768077110,3),(2134863284656758785,'1e58c34e535840c8ae9b140b3e1e7574','c3d55d4863a0456592b56d2a2b10c7cd','3dcd3dc023234abc8892001426d1d3ec','阶段 2',0,1797826045559,1797826045559,1),(2134863284694507522,'d82da88738904f22ad1fa35e8970b129','c3d55d4863a0456592b56d2a2b10c7cd','ce78243933964da78c09c9122c043053','阶段 3',1,1797826045569,1797826045569,3),(2134952478301335553,'ee41c0b09d02422a958916e52e1773d0','bbeea5c540e54e978138640893ccd242','3dcd3dc023234abc8892001426d1d3ec','阶段 2',0,1797847310982,1797847825159,1),(2134952478309724163,'e9b5d6115e7b497db4ec3b8845a96941','bbeea5c540e54e978138640893ccd242','ce78243933964da78c09c9122c043053','阶段 3',1,1797847310984,1797847825162,3),(2134994471890038786,'c82f77a736bc46b388e76f65989a99f6','85388d6e790546098860b09c5dd2b960','3dcd3dc023234abc8892001426d1d3ec','代码部署',0,1797857323034,1798095610355,1),(2134994471915204609,'402b49bd5d9b4c2ab379dc4d55ea1b9c','85388d6e790546098860b09c5dd2b960','a1b2c3d4e5f64789a0b1c2d3e4f5a601','审批',1,1797857323040,1798095610358,3),(2134994471915204611,'db94b9776e1349d2a092d9f1f0c1230b','85388d6e790546098860b09c5dd2b960','a1b2c3d4e5f64789a0b1c2d3e4f5a602','代码合并',2,1797857323040,1798095610359,5),(2135294986109665281,'b738a7eb04f74c18abfb014c807373b4','42ae01b100a24c0eb5316e1adc44c18c','07db7de5f7df4b7fa570ef9b14af24e9','阶段 1',0,1797928971207,1797928971207,1),(2135294986113859586,'0da271e7b3d94a1f8c046d4fa9de50ed','42ae01b100a24c0eb5316e1adc44c18c','3dcd3dc023234abc8892001426d1d3ec','部署',1,1797928971209,1797928971209,3),(2135294986118053891,'ce47d7c831814da78d6744d2ff6d75a6','42ae01b100a24c0eb5316e1adc44c18c','a13bf21127284a348ae151e78bbecc0c','等待',2,1797928971209,1797928971209,5),(2135294986122248193,'39665e2c15274176a5bd3c9ad3c06437','42ae01b100a24c0eb5316e1adc44c18c','ce78243933964da78c09c9122c043053','自动化',3,1797928971210,1797928971210,7),(2135294986122248195,'f3a6e42cbdca4ab78f51a98fda71a009','42ae01b100a24c0eb5316e1adc44c18c','a1b2c3d4e5f64789a0b1c2d3e4f5a601','PR 审核',4,1797928971211,1797928971211,9),(2135294986126442498,'1cff6f59ef2242819c572406c7f833db','42ae01b100a24c0eb5316e1adc44c18c','a1b2c3d4e5f64789a0b1c2d3e4f5a602','代码何如',5,1797928971211,1797928971211,11);
/*!40000 ALTER TABLE `pipeline_stage` ENABLE KEYS */;
UNLOCK TABLES;

--
-- Table structure for table `pipeline_template`
--

DROP TABLE IF EXISTS `pipeline_template`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `pipeline_template` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `template_id` varchar(64) NOT NULL COMMENT '模版ID',
  `template_name` varchar(128) NOT NULL COMMENT '模版名称',
  `stage` varchar(16) NOT NULL DEFAULT 'dev' COMMENT '适用阶段 dev/staging/prod',
  `description` varchar(512) DEFAULT NULL COMMENT '模版说明',
  `stage_list` longtext NOT NULL COMMENT '编排JSON，与流水线详情的 stageList 对象同构',
  `copy_count` int NOT NULL DEFAULT '0' COMMENT '被复制次数',
  `create_user` varchar(64) DEFAULT NULL COMMENT '创建人ID',
  `create_user_name` varchar(128) DEFAULT NULL COMMENT '创建人名称',
  `create_time` bigint DEFAULT NULL COMMENT '创建时间',
  `update_time` bigint DEFAULT NULL COMMENT '更新时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_template_id` (`template_id`),
  KEY `idx_template_stage` (`stage`),
  KEY `idx_template_name` (`template_name`)
) ENGINE=InnoDB AUTO_INCREMENT=2135294885983240195 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='流水线模版';
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Dumping data for table `pipeline_template`
--

LOCK TABLES `pipeline_template` WRITE;
/*!40000 ALTER TABLE `pipeline_template` DISABLE KEYS */;
INSERT INTO `pipeline_template` VALUES (2133570657004081153,'c48f1fec4dff481e97c3e446ccf3f98c','测试流水线模版','dev','用户测试制品上传的模版','[{\"stageId\":\"ST-mxrnpp6j2992o\",\"stageName\":\"构建\",\"type\":0,\"pipelineId\":\"c48f1fec4dff481e97c3e446ccf3f98c\",\"configId\":\"07db7de5f7df4b7fa570ef9b14af24e9\",\"nodes\":[{\"nodeId\":\"EN-mxuiablf18crx\",\"stageId\":\"ST-mxrnpp6j2992o\",\"nodeName\":\"代码构建\",\"type\":0,\"pipelineId\":\"c48f1fec4dff481e97c3e446ccf3f98c\",\"configDetail\":{\"actionId\":\"62a0f23ab666417e9a7116d4e78a70a4\",\"paramList\":{\"pomPath\":\"pom.xml\"},\"compareInfo\":[{\"compareKey\":\"status\",\"description\":\"构建状态\",\"operator\":\"=\",\"valueType\":\"integer\",\"value\":\"1\",\"showCompare\":false}]}}]},{\"stageId\":\"ST-mxuiaesu2oeqo\",\"stageName\":\"制品上传\",\"type\":1,\"pipelineId\":\"c48f1fec4dff481e97c3e446ccf3f98c\",\"configId\":\"7b1c9e4d2f8a4c6e9b3d5a7f1e2c4d68\",\"nodes\":[{\"nodeId\":\"EN-mxuiawbv3fefj\",\"stageId\":\"ST-mxuiaesu2oeqo\",\"nodeName\":\"制品上传\",\"type\":1,\"pipelineId\":\"c48f1fec4dff481e97c3e446ccf3f98c\",\"configDetail\":{\"actionId\":\"5f8e2a1c9d3b4e6f8a1c3e5d7b9f2a4c\",\"paramList\":{},\"compareInfo\":[]}}]}]',2,'d595a3d55b4e47978dd25cb8acb3e753','windy',1797517859113,1797690179070),(2134863228906070018,'370313d1f3694310a64ffdb14e86c3d2','预发模版','staging','','[{\"stageId\":\"ST-mxwqg2x834bkk\",\"stageName\":\"阶段 2\",\"type\":0,\"pipelineId\":\"370313d1f3694310a64ffdb14e86c3d2\",\"configId\":\"3dcd3dc023234abc8892001426d1d3ec\",\"nodes\":[{\"nodeId\":\"EN-mxwqg8mk4w1d9\",\"stageId\":\"ST-mxwqg2x834bkk\",\"nodeName\":\"环境部署\",\"type\":0,\"pipelineId\":\"370313d1f3694310a64ffdb14e86c3d2\",\"configDetail\":{\"actionId\":\"24a60706af63443e9721b8653b67fb3a\",\"paramList\":{\"envId\":\"1d2f6a32872b42688dddb6f6cbd29b6b\"},\"compareInfo\":[]}}]},{\"stageId\":\"ST-mxwqgand5qgh4\",\"stageName\":\"阶段 3\",\"type\":1,\"pipelineId\":\"370313d1f3694310a64ffdb14e86c3d2\",\"configId\":\"ce78243933964da78c09c9122c043053\",\"nodes\":[{\"nodeId\":\"EN-mxwqgf9o68bwg\",\"stageId\":\"ST-mxwqgand5qgh4\",\"nodeName\":\"功能测试\",\"type\":1,\"pipelineId\":\"370313d1f3694310a64ffdb14e86c3d2\",\"configDetail\":{\"actionId\":\"08fd64be475c49c89daf872a540fe99e\",\"paramList\":{\"taskId\":\"\"},\"compareInfo\":[{\"compareKey\":\"percent\",\"description\":\"执行成功率\",\"operator\":\">=\",\"valueType\":\"integer\",\"value\":\"90\",\"showCompare\":true}]}}]}]',2,'d595a3d55b4e47978dd25cb8acb3e753','windy',1797826032267,1797847289150),(2134988891146231809,'dec71d884a6d4bcbae6ce0b52ecc3a1a','生产流水线','prod','','[{\"stageId\":\"ST-mxx8zzm91ta2l\",\"stageName\":\"代码部署\",\"type\":0,\"pipelineId\":\"dec71d884a6d4bcbae6ce0b52ecc3a1a\",\"configId\":\"3dcd3dc023234abc8892001426d1d3ec\",\"nodes\":[{\"nodeId\":\"EN-mxx90ahl2hgik\",\"stageId\":\"ST-mxx8zzm91ta2l\",\"nodeName\":\"环境部署\",\"type\":0,\"pipelineId\":\"dec71d884a6d4bcbae6ce0b52ecc3a1a\",\"configDetail\":{\"actionId\":\"24a60706af63443e9721b8653b67fb3a\",\"paramList\":{},\"compareInfo\":[]}}]},{\"stageId\":\"ST-mxx90ez53s314\",\"stageName\":\"审批\",\"type\":1,\"pipelineId\":\"dec71d884a6d4bcbae6ce0b52ecc3a1a\",\"configId\":\"5851a43339974fa6b9100c7509502a21\",\"nodes\":[{\"nodeId\":\"EN-mxx90oh94fh0h\",\"stageId\":\"ST-mxx90ez53s314\",\"nodeName\":\"审批\",\"type\":1,\"pipelineId\":\"dec71d884a6d4bcbae6ce0b52ecc3a1a\",\"configDetail\":{\"actionId\":\"89de9bdb09a647d2b43c8c386e12d413\",\"paramList\":{\"maxWait\":\"604800\"},\"compareInfo\":[]}}]},{\"stageId\":\"ST-mxx90rr85vfv2\",\"stageName\":\"代码合并\",\"type\":2,\"pipelineId\":\"dec71d884a6d4bcbae6ce0b52ecc3a1a\",\"configId\":\"3884dbd25e974a508554bf575648fa92\",\"nodes\":[{\"nodeId\":\"EN-mxx90v9u6hcv1\",\"stageId\":\"ST-mxx90rr85vfv2\",\"nodeName\":\"合入主干\",\"type\":2,\"pipelineId\":\"dec71d884a6d4bcbae6ce0b52ecc3a1a\",\"configDetail\":{\"actionId\":\"34dabe9de45543fdafd3031875c4d4ca\",\"paramList\":{\"deleteBranch\":\"false\"},\"compareInfo\":[]}}]}]',1,'d595a3d55b4e47978dd25cb8acb3e753','windy',1797855992481,1797855992481),(2135294885983240194,'473c0d7703f8427da17f4ade6a0b55dd','发布流水线','pr','','[{\"stageId\": \"ST-mxygdjuw1aouk\", \"stageName\": \"阶段 1\", \"type\": 0, \"pipelineId\": \"473c0d7703f8427da17f4ade6a0b55dd\", \"configId\": \"07db7de5f7df4b7fa570ef9b14af24e9\", \"nodes\": [{\"nodeId\": \"EN-mxygdmfl2flff\", \"stageId\": \"ST-mxygdjuw1aouk\", \"nodeName\": \"代码构建\", \"type\": 0, \"parallel\": false, \"pipelineId\": \"473c0d7703f8427da17f4ade6a0b55dd\", \"configDetail\": {\"actionId\": \"62a0f23ab666417e9a7116d4e78a70a4\", \"paramList\": {\"pomPath\": \"pom.xml\"}, \"compareInfo\": [{\"compareKey\": \"status\", \"description\": \"构建状态\", \"operator\": \"=\", \"valueType\": \"integer\", \"value\": \"1\", \"showCompare\": false}]}}]}, {\"stageId\": \"ST-mxygdp2a3juj9\", \"stageName\": \"部署\", \"type\": 1, \"pipelineId\": \"473c0d7703f8427da17f4ade6a0b55dd\", \"configId\": \"3dcd3dc023234abc8892001426d1d3ec\", \"nodes\": [{\"nodeId\": \"EN-mxygenym4aj1b\", \"stageId\": \"ST-mxygdp2a3juj9\", \"nodeName\": \"环境部署\", \"type\": 1, \"parallel\": false, \"pipelineId\": \"473c0d7703f8427da17f4ade6a0b55dd\", \"configDetail\": {\"actionId\": \"24a60706af63443e9721b8653b67fb3a\", \"paramList\": {\"envId\": \"1d2f6a32872b42688dddb6f6cbd29b6b\"}, \"compareInfo\": []}}]}, {\"stageId\": \"ST-mxygeqwr5iznz\", \"stageName\": \"等待\", \"type\": 2, \"pipelineId\": \"473c0d7703f8427da17f4ade6a0b55dd\", \"configId\": \"a13bf21127284a348ae151e78bbecc0c\", \"nodes\": [{\"nodeId\": \"EN-mxygev906we80\", \"stageId\": \"ST-mxygeqwr5iznz\", \"nodeName\": \"等待执行\", \"type\": 2, \"parallel\": false, \"pipelineId\": \"473c0d7703f8427da17f4ade6a0b55dd\", \"configDetail\": {\"actionId\": \"304d5182969945dda37bf974bc322c83\", \"paramList\": {\"waitTime\": \"300\"}, \"compareInfo\": []}}]}, {\"stageId\": \"ST-mxygf92c7wjkx\", \"stageName\": \"自动化\", \"type\": 3, \"pipelineId\": \"473c0d7703f8427da17f4ade6a0b55dd\", \"configId\": \"ce78243933964da78c09c9122c043053\", \"nodes\": [{\"nodeId\": \"EN-mxygfihc8uiml\", \"stageId\": \"ST-mxygf92c7wjkx\", \"nodeName\": \"功能测试\", \"type\": 3, \"parallel\": false, \"pipelineId\": \"473c0d7703f8427da17f4ade6a0b55dd\", \"configDetail\": {\"actionId\": \"08fd64be475c49c89daf872a540fe99e\", \"paramList\": {}, \"compareInfo\": [{\"compareKey\": \"percent\", \"description\": \"执行成功率\", \"operator\": \">=\", \"valueType\": \"integer\", \"value\": \"90\", \"showCompare\": true}]}}]}, {\"stageId\": \"ST-mxygfnit92qlo\", \"stageName\": \"PR 审核\", \"type\": 4, \"pipelineId\": \"473c0d7703f8427da17f4ade6a0b55dd\", \"configId\": \"a1b2c3d4e5f64789a0b1c2d3e4f5a601\", \"nodes\": [{\"nodeId\": \"EN-mxygg1fzangav\", \"stageId\": \"ST-mxygfnit92qlo\", \"nodeName\": \"PR审核\", \"type\": 4, \"parallel\": true, \"pipelineId\": \"473c0d7703f8427da17f4ade6a0b55dd\", \"configDetail\": {\"actionId\": \"a1b2c3d4e5f64789a0b1c2d3e4f5b601\", \"paramList\": {}, \"compareInfo\": []}}]}, {\"stageId\": \"ST-mxygg91lb7cvj\", \"stageName\": \"代码何如\", \"type\": 5, \"pipelineId\": \"473c0d7703f8427da17f4ade6a0b55dd\", \"configId\": \"a1b2c3d4e5f64789a0b1c2d3e4f5a602\", \"nodes\": [{\"nodeId\": \"EN-mxyggpzfcwdls\", \"stageId\": \"ST-mxygg91lb7cvj\", \"nodeName\": \"合并PR\", \"type\": 5, \"parallel\": false, \"pipelineId\": \"473c0d7703f8427da17f4ade6a0b55dd\", \"configDetail\": {\"actionId\": \"a1b2c3d4e5f64789a0b1c2d3e4f5b602\", \"paramList\": {}, \"compareInfo\": []}}]}]',1,'d595a3d55b4e47978dd25cb8acb3e753','windy',1797928947335,1797928947335);
/*!40000 ALTER TABLE `pipeline_template` ENABLE KEYS */;
UNLOCK TABLES;

--
-- Table structure for table `plugin_info`
--

DROP TABLE IF EXISTS `plugin_info`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `plugin_info` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `plugin_name` varchar(64) NOT NULL COMMENT '插件名称',
  `plugin_type` int NOT NULL DEFAULT '1' COMMENT '插件类型 1 模版插件',
  `file_data` mediumblob NOT NULL COMMENT '文件内容',
  `plugin_id` varchar(64) NOT NULL COMMENT '插件Id',
  `status` int NOT NULL DEFAULT '2' COMMENT '是否可用 1可用 2 不可用',
  `create_time` bigint NOT NULL COMMENT '创建时间',
  `update_time` bigint DEFAULT NULL COMMENT '修改时间',
  `hash_value` varchar(64) DEFAULT NULL COMMENT '文件hash值',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_plugin_id` (`plugin_id`),
  KEY `idx_plugin_name_status` (`plugin_name`,`status`),
  KEY `idx_status` (`status`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Dumping data for table `plugin_info`
--

LOCK TABLES `plugin_info` WRITE;
/*!40000 ALTER TABLE `plugin_info` DISABLE KEYS */;
/*!40000 ALTER TABLE `plugin_info` ENABLE KEYS */;
UNLOCK TABLES;

--
-- Table structure for table `publish_bind`
--

DROP TABLE IF EXISTS `publish_bind`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `publish_bind` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `branch` varchar(100) NOT NULL COMMENT '分支名称',
  `service_id` varchar(64) NOT NULL COMMENT '服务id',
  `pipeline_id` varchar(64) NOT NULL COMMENT '流水线id',
  `publish_id` varchar(64) NOT NULL COMMENT '发布Id',
  `publish_line` varchar(64) DEFAULT '' COMMENT '关联的发布流水线id',
  `status` int NOT NULL DEFAULT '1' COMMENT '发布状态 1 待发布  2 发布中',
  `create_time` bigint NOT NULL COMMENT '创建时间',
  `update_time` bigint DEFAULT NULL COMMENT '修改时间',
  `message` varchar(256) DEFAULT NULL COMMENT '分支发布描述信息',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_service_id_branch` (`service_id`,`branch`),
  KEY `idx_publish_id` (`publish_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Dumping data for table `publish_bind`
--

LOCK TABLES `publish_bind` WRITE;
/*!40000 ALTER TABLE `publish_bind` DISABLE KEYS */;
/*!40000 ALTER TABLE `publish_bind` ENABLE KEYS */;
UNLOCK TABLES;

--
-- Table structure for table `resource`
--

DROP TABLE IF EXISTS `resource`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `resource` (
  `id` bigint NOT NULL AUTO_INCREMENT COMMENT 'Primary key, auto-incremented',
  `resource_id` varchar(64) NOT NULL DEFAULT '' COMMENT '资源ID',
  `resource_name` varchar(255) NOT NULL COMMENT '资源名称',
  `parent_id` varchar(64) DEFAULT NULL COMMENT '父节点ID',
  `sort_order` int DEFAULT NULL COMMENT '排序',
  `content` varchar(2048) DEFAULT NULL COMMENT '资源内容',
  `visible` tinyint(1) NOT NULL DEFAULT '1' COMMENT '是否可见',
  `icon` varchar(255) DEFAULT NULL COMMENT '资源icon',
  `create_time` bigint NOT NULL COMMENT '创建时间',
  `update_time` bigint NOT NULL COMMENT '修改时间',
  `operate` varchar(10) DEFAULT NULL COMMENT '资源操作类型',
  `resource_type` int NOT NULL DEFAULT '1' COMMENT '资源类型(1 权限菜单 2 接口资源)',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_resource_id` (`resource_id`)
) ENGINE=InnoDB AUTO_INCREMENT=2133457248255307785 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='资源表';
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Dumping data for table `resource`
--

LOCK TABLES `resource` WRITE;
/*!40000 ALTER TABLE `resource` DISABLE KEYS */;
INSERT INTO `resource` VALUES (3,'5ec9cf42c9be42c8bf5fe80becaa0b81','个人工作台-菜单',NULL,1,'m10000',0,NULL,1729251038123,1729490156389,'GET',2),(4,'11f53ad0e5d74271acc3a54ab49fcf8f','空间-菜单',NULL,1,'m10001',0,NULL,1729479075905,1729479159991,'GET',2),(5,'d614ef76633f430f87d6a106a18c5456','服务列表-菜单',NULL,NULL,'m10002',0,NULL,1729479150049,1729479150049,'GET',2),(6,'661134052c5940bfa7352631d111a2b0','API 管理-菜单',NULL,NULL,'m10003',0,NULL,1729479192318,1729479192318,'GET',2),(7,'b154bfe0d1794d45995b43f64736ebeb','变更列表',NULL,NULL,'m10004',0,NULL,1729479235014,1729479235014,'GET',2),(8,'a2d2cb4268b9464e927ee5dde0f5f6a1','发布管理-菜单',NULL,NULL,'m10005',0,NULL,1729479259634,1729479259634,'GET',2),(9,'3b3fdf57d0144ba2b35ddbb04b205f52','流水线模版/流水线节点-菜单',NULL,NULL,'m10006',0,NULL,1729479360833,1729479360833,'GET',2),(10,'602a55cc3cad46119ecf1cc2b3711e1d','功能测试集-菜单',NULL,NULL,'m10007',0,NULL,1729479393377,1729479393377,'GET',2),(11,'445c003a63e7470ca207a81395237b90','端到端测试-菜单',NULL,NULL,'m10008',0,NULL,1729479416565,1729479416565,'GET',2),(12,'ddf1ebba0d8d47adb854316a6fd734da','模版管理-菜单',NULL,NULL,'m10009',0,NULL,1729479443148,1729479443148,'GET',2),(13,'4e0d5e38ab9c49f9aac800d56faaaa62','任务管理-菜单',NULL,NULL,'m10010',0,NULL,1729479466180,1729479466180,'GET',2),(14,'afcda114c6a74bd0af2d4689bc3e291c','系统配置-菜单',NULL,NULL,'m10011',0,NULL,1729479493325,1729479493325,'GET',2),(15,'6005aa08f0654ba7a472ed141f0ac2f4','用户角色管理-菜单',NULL,NULL,'m10012',0,NULL,1729479545890,1729479545890,'GET',2),(16,'f56084e422ad47bd9ec6db947d0103b8','环境管理-菜单',NULL,NULL,'m10013',0,NULL,1729479579035,1729479579035,'GET',2),(17,'dd93e97155474881acfdcd85e1e82a1d','监控-菜单',NULL,NULL,'m10014',0,NULL,1729479789969,1729479789969,'GET',2),(18,'bc61847f6157470aa5f43357319620e4','工作空间-菜单',NULL,NULL,'m10015',0,NULL,1729490009789,1729490009789,'GET',2),(19,'14c97e8e22114ed39311c552a458bb99','服务管理-菜单',NULL,NULL,'m10016',0,NULL,1729490033258,1729490033258,'GET',2),(20,'2143e3e0ea3b4ca8a1363705e76afbbd','流水线管理-菜单',NULL,NULL,'m10017',0,NULL,1729490066505,1729490066505,'GET',2),(21,'de6fc3b200e146b298afcff2c3e37da5','用例管理-菜单',NULL,NULL,'m10018',0,NULL,1729490084762,1729490084762,'GET',2),(22,'2604a737963942f6aef116217f7f2e89','系统管理-菜单',NULL,NULL,'m10019',0,NULL,1729490107995,1729490107995,'GET',2),(23,'7686bfb566964a2b93b1c076f825cca6','发布审批-按钮',NULL,0,'m10020',0,NULL,1729747055432,1734490153951,'GET',2),(2133457248238530562,'perm:8739478c38e9b3a4417262fb73249558','用户角色-查看',NULL,10,'auth:read',1,NULL,1797490820354,1797490820354,'*',1),(2133457248238530563,'perm:898e9cb68932bf5ce5528d85178efaa6','用户角色-管理',NULL,11,'auth:write',1,NULL,1797490820355,1797490820355,'*',1),(2133457248238530564,'perm:20a87a981e9f78e9b850a3106a2057a8','需求工作项-查看',NULL,20,'demand:read',1,NULL,1797490820355,1797490820355,'*',1),(2133457248238530565,'perm:fbebd27a26bdf7509e5398f1cebfdf1d','需求工作项-管理',NULL,21,'demand:write',1,NULL,1797490820356,1797490820356,'*',1),(2133457248242724865,'perm:833e3c79a556eaceb3deb24185051a02','测试用例-查看',NULL,30,'feature:read',1,NULL,1797490820356,1797490820356,'*',1),(2133457248246919170,'perm:da6eb1b3caf5c4f0c63800a9f2ca2c45','测试用例-管理',NULL,31,'feature:write',1,NULL,1797490820356,1797490820356,'*',1),(2133457248246919171,'perm:849f4797aa3f39bf5a3636264ee2dfa2','测试用例-执行',NULL,32,'feature:execute',1,NULL,1797490820357,1797490820357,'*',1),(2133457248246919172,'perm:f6596f12d9475b93277f6652cf34a5f9','流水线-查看',NULL,40,'pipeline:read',1,NULL,1797490820357,1797490820357,'*',1),(2133457248246919173,'perm:25f4aeedba709f796bd5cd1c92b251ce','流水线-管理',NULL,41,'pipeline:write',1,NULL,1797490820358,1797490820358,'*',1),(2133457248251113473,'perm:b7d6622ebcadcc5f9031ebd512b20194','流水线-执行',NULL,42,'pipeline:execute',1,NULL,1797490820358,1797490820358,'*',1),(2133457248251113474,'perm:4751008a56886a7b5688b66071afd61c','流水线-审批',NULL,43,'pipeline:approve',1,NULL,1797490820358,1797490820358,'*',1),(2133457248251113475,'perm:a956e72a5b417714038e7059cc358569','服务管理-查看',NULL,50,'service:read',1,NULL,1797490820358,1797490820358,'*',1),(2133457248251113476,'perm:e5000e2b3ee76adcbe28afc5869191c9','服务管理-管理',NULL,51,'service:write',1,NULL,1797490820359,1797490820359,'*',1),(2133457248255307778,'perm:dd6f52e4b2ba6ae28784e920ce966ce5','度量统计-查看',NULL,60,'metrics:read',1,NULL,1797490820359,1797490820359,'*',1),(2133457248255307779,'perm:e99fb6d438716a8e0d05a035c33d7f81','系统配置-查看',NULL,70,'system:read',1,NULL,1797490820359,1797490820359,'*',1),(2133457248255307780,'perm:79052a820e9acb1bf9719fe67058bafe','系统配置-管理',NULL,71,'system:write',1,NULL,1797490820360,1797490820360,'*',1),(2133457248255307781,'9b8f6be42458c130ce6ecc6691305a3e','系统审计-菜单',NULL,NULL,'m10021',0,NULL,1766112000000,1766112000000,'GET',2),(2133457248255307782,'perm:df76e87fe9ac561770cf9d3146cb6034','系统审计-查看',NULL,12,'audit:read',1,NULL,1766112000000,1766112000000,'*',1),(2133457248255307783,'perm:2d496514872f9ade33711583b728f652','环境管理-查看',NULL,52,'env:read',1,NULL,1798172969642,1798172969642,'*',1),(2133457248255307784,'perm:2b62580790ab33417ddb07f6c94ac4ac','环境管理-管理',NULL,53,'env:write',1,NULL,1798172969642,1798172969642,'*',1);
/*!40000 ALTER TABLE `resource` ENABLE KEYS */;
UNLOCK TABLES;

--
-- Table structure for table `resource_member`
--

DROP TABLE IF EXISTS `resource_member`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `resource_member` (
  `id` bigint unsigned NOT NULL AUTO_INCREMENT,
  `resource_id` varchar(64) DEFAULT NULL COMMENT '资源ID',
  `relation_id` varchar(64) DEFAULT NULL COMMENT '用户、组织ID',
  `create_time` bigint NOT NULL COMMENT '创建时间',
  `member_type` varchar(20) DEFAULT NULL COMMENT '关联成员类型',
  PRIMARY KEY (`id`),
  KEY `idx_resource_member_type` (`resource_id`,`member_type`),
  KEY `idx_relation_member_type` (`relation_id`,`member_type`)
) ENGINE=InnoDB AUTO_INCREMENT=2134149964325191683 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Dumping data for table `resource_member`
--

LOCK TABLES `resource_member` WRITE;
/*!40000 ALTER TABLE `resource_member` DISABLE KEYS */;
INSERT INTO `resource_member` VALUES (2133148101794095106,'97fd56a58b824582855243366b887e2b','d595a3d55b4e47978dd25cb8acb3e753',1797417114099,'space'),(2133419483182526466,'d03f6cf3d25445ff8f10076d7018a20d','d595a3d55b4e47978dd25cb8acb3e753',1797481816465,'space'),(2133555373477199874,'db1734070f864206821a8b0ce3b6ccfe','d595a3d55b4e47978dd25cb8acb3e753',1797514215236,'service');
/*!40000 ALTER TABLE `resource_member` ENABLE KEYS */;
UNLOCK TABLES;

--
-- Table structure for table `role`
--

DROP TABLE IF EXISTS `role`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `role` (
  `id` bigint NOT NULL AUTO_INCREMENT COMMENT 'Primary key, auto-incremented',
  `role_id` varchar(64) NOT NULL DEFAULT '' COMMENT '角色ID',
  `role_name` varchar(255) NOT NULL COMMENT '角色名称',
  `description` varchar(1024) DEFAULT NULL COMMENT '角色描述',
  `sort` int DEFAULT NULL COMMENT '排序',
  `status` tinyint NOT NULL DEFAULT '1' COMMENT '状态',
  `create_time` bigint NOT NULL COMMENT '创建时间',
  `update_time` bigint NOT NULL COMMENT '更新时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_role_id` (`role_id`)
) ENGINE=InnoDB AUTO_INCREMENT=2133462058119557132 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='角色表';
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Dumping data for table `role`
--

LOCK TABLES `role` WRITE;
/*!40000 ALTER TABLE `role` DISABLE KEYS */;
INSERT INTO `role` VALUES (2133462058119557122,'f123e67774a97eea6b60e50c9154db09','平台超级管理员','平台最高权限角色：拥有全部菜单与接口权限点，负责系统配置、用户授权与环境管理，仅授予平台管理员',1,1,1767000000000,1767000000000),(2133462058119557123,'032e2dd06ee11e101031f52471da0548','运维管理员','负责环境管理、监控与系统配置运维，拥有环境与系统配置读写权限，不含用户授权与审计',2,1,1767000000000,1767000000000),(2133462058119557124,'3b763e7bc26893f38b9c823ff07d3703','审计员','仅可查看系统审计日志，只读角色，与运维管理职责分离',3,1,1767000000000,1767000000000),(2133462058119557125,'02e7cf719d46d74ab38c30bb23d1b052','基础成员','全员默认角色：可使用工作台、空间与效能入口，拥有需求/用例/度量只读权限',4,1,1767000000000,1767000000000),(2133462058119557126,'67a9f727b696f2287be1737291c65e0d','产品经理','负责需求、缺陷、迭代与看板管理，拥有需求工作项管理与用例/流水线只读权限',5,1,1767000000000,1767000000000),(2133462058119557127,'b3308a64a67e4403857afaa4c1a9d624','开发者','负责服务配置、流水线编排与执行、开发与预发发布，拥有服务与流水线读写执行权限',6,1,1767000000000,1767000000000),(2133462058119557128,'b773189b32a11bf29673db361196063e','测试工程师','负责测试用例、测试任务与缺陷管理，拥有用例读写执行与需求管理权限',7,1,1767000000000,1767000000000),(2133462058119557129,'d8cd106fb20ac9d83f757de063853ea6','发布管理员','负责预发/生产发布执行、制品与环境维护，拥有流水线执行、环境管理与发布配置权限，不含审批权限',8,1,1767000000000,1767000000000),(2133462058119557130,'eb7ffe63b8460b9b58fa20cbb0509872','发布审批人','仅负责流水线发布审批，拥有审批与只读查看权限，与发布管理员互斥以满足职责分离',9,1,1767000000000,1767000000000),(2133462058119557131,'f5e801bda028c0bbbe0191886cbf96ec','只读访客','各模块只读访问，适用于管理层与外部协作者查看',10,1,1767000000000,1767000000000);
/*!40000 ALTER TABLE `role` ENABLE KEYS */;
UNLOCK TABLES;

--
-- Table structure for table `role_resource`
--

DROP TABLE IF EXISTS `role_resource`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `role_resource` (
  `resource_id` varchar(64) NOT NULL COMMENT '资源ID',
  `role_id` varchar(64) NOT NULL COMMENT '角色ID',
  PRIMARY KEY (`resource_id`,`role_id`),
  KEY `idx_role_id` (`role_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='角色资源关联表';
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Dumping data for table `role_resource`
--

LOCK TABLES `role_resource` WRITE;
/*!40000 ALTER TABLE `role_resource` DISABLE KEYS */;
INSERT INTO `role_resource` VALUES ('11f53ad0e5d74271acc3a54ab49fcf8f','02e7cf719d46d74ab38c30bb23d1b052'),('5ec9cf42c9be42c8bf5fe80becaa0b81','02e7cf719d46d74ab38c30bb23d1b052'),('afcda114c6a74bd0af2d4689bc3e291c','02e7cf719d46d74ab38c30bb23d1b052'),('bc61847f6157470aa5f43357319620e4','02e7cf719d46d74ab38c30bb23d1b052'),('perm:20a87a981e9f78e9b850a3106a2057a8','02e7cf719d46d74ab38c30bb23d1b052'),('perm:833e3c79a556eaceb3deb24185051a02','02e7cf719d46d74ab38c30bb23d1b052'),('perm:dd6f52e4b2ba6ae28784e920ce966ce5','02e7cf719d46d74ab38c30bb23d1b052'),('11f53ad0e5d74271acc3a54ab49fcf8f','032e2dd06ee11e101031f52471da0548'),('2604a737963942f6aef116217f7f2e89','032e2dd06ee11e101031f52471da0548'),('5ec9cf42c9be42c8bf5fe80becaa0b81','032e2dd06ee11e101031f52471da0548'),('a2d2cb4268b9464e927ee5dde0f5f6a1','032e2dd06ee11e101031f52471da0548'),('afcda114c6a74bd0af2d4689bc3e291c','032e2dd06ee11e101031f52471da0548'),('bc61847f6157470aa5f43357319620e4','032e2dd06ee11e101031f52471da0548'),('dd93e97155474881acfdcd85e1e82a1d','032e2dd06ee11e101031f52471da0548'),('f56084e422ad47bd9ec6db947d0103b8','032e2dd06ee11e101031f52471da0548'),('perm:20a87a981e9f78e9b850a3106a2057a8','032e2dd06ee11e101031f52471da0548'),('perm:2b62580790ab33417ddb07f6c94ac4ac','032e2dd06ee11e101031f52471da0548'),('perm:2d496514872f9ade33711583b728f652','032e2dd06ee11e101031f52471da0548'),('perm:79052a820e9acb1bf9719fe67058bafe','032e2dd06ee11e101031f52471da0548'),('perm:833e3c79a556eaceb3deb24185051a02','032e2dd06ee11e101031f52471da0548'),('perm:a956e72a5b417714038e7059cc358569','032e2dd06ee11e101031f52471da0548'),('perm:dd6f52e4b2ba6ae28784e920ce966ce5','032e2dd06ee11e101031f52471da0548'),('perm:e99fb6d438716a8e0d05a035c33d7f81','032e2dd06ee11e101031f52471da0548'),('perm:f6596f12d9475b93277f6652cf34a5f9','032e2dd06ee11e101031f52471da0548'),('2604a737963942f6aef116217f7f2e89','3b763e7bc26893f38b9c823ff07d3703'),('9b8f6be42458c130ce6ecc6691305a3e','3b763e7bc26893f38b9c823ff07d3703'),('perm:df76e87fe9ac561770cf9d3146cb6034','3b763e7bc26893f38b9c823ff07d3703'),('11f53ad0e5d74271acc3a54ab49fcf8f','67a9f727b696f2287be1737291c65e0d'),('5ec9cf42c9be42c8bf5fe80becaa0b81','67a9f727b696f2287be1737291c65e0d'),('afcda114c6a74bd0af2d4689bc3e291c','67a9f727b696f2287be1737291c65e0d'),('bc61847f6157470aa5f43357319620e4','67a9f727b696f2287be1737291c65e0d'),('perm:20a87a981e9f78e9b850a3106a2057a8','67a9f727b696f2287be1737291c65e0d'),('perm:833e3c79a556eaceb3deb24185051a02','67a9f727b696f2287be1737291c65e0d'),('perm:dd6f52e4b2ba6ae28784e920ce966ce5','67a9f727b696f2287be1737291c65e0d'),('perm:f6596f12d9475b93277f6652cf34a5f9','67a9f727b696f2287be1737291c65e0d'),('perm:fbebd27a26bdf7509e5398f1cebfdf1d','67a9f727b696f2287be1737291c65e0d'),('11f53ad0e5d74271acc3a54ab49fcf8f','b3308a64a67e4403857afaa4c1a9d624'),('14c97e8e22114ed39311c552a458bb99','b3308a64a67e4403857afaa4c1a9d624'),('2143e3e0ea3b4ca8a1363705e76afbbd','b3308a64a67e4403857afaa4c1a9d624'),('3b3fdf57d0144ba2b35ddbb04b205f52','b3308a64a67e4403857afaa4c1a9d624'),('5ec9cf42c9be42c8bf5fe80becaa0b81','b3308a64a67e4403857afaa4c1a9d624'),('661134052c5940bfa7352631d111a2b0','b3308a64a67e4403857afaa4c1a9d624'),('a2d2cb4268b9464e927ee5dde0f5f6a1','b3308a64a67e4403857afaa4c1a9d624'),('afcda114c6a74bd0af2d4689bc3e291c','b3308a64a67e4403857afaa4c1a9d624'),('bc61847f6157470aa5f43357319620e4','b3308a64a67e4403857afaa4c1a9d624'),('d614ef76633f430f87d6a106a18c5456','b3308a64a67e4403857afaa4c1a9d624'),('perm:20a87a981e9f78e9b850a3106a2057a8','b3308a64a67e4403857afaa4c1a9d624'),('perm:25f4aeedba709f796bd5cd1c92b251ce','b3308a64a67e4403857afaa4c1a9d624'),('perm:2d496514872f9ade33711583b728f652','b3308a64a67e4403857afaa4c1a9d624'),('perm:833e3c79a556eaceb3deb24185051a02','b3308a64a67e4403857afaa4c1a9d624'),('perm:a956e72a5b417714038e7059cc358569','b3308a64a67e4403857afaa4c1a9d624'),('perm:b7d6622ebcadcc5f9031ebd512b20194','b3308a64a67e4403857afaa4c1a9d624'),('perm:dd6f52e4b2ba6ae28784e920ce966ce5','b3308a64a67e4403857afaa4c1a9d624'),('perm:e5000e2b3ee76adcbe28afc5869191c9','b3308a64a67e4403857afaa4c1a9d624'),('perm:f6596f12d9475b93277f6652cf34a5f9','b3308a64a67e4403857afaa4c1a9d624'),('perm:fbebd27a26bdf7509e5398f1cebfdf1d','b3308a64a67e4403857afaa4c1a9d624'),('11f53ad0e5d74271acc3a54ab49fcf8f','b773189b32a11bf29673db361196063e'),('445c003a63e7470ca207a81395237b90','b773189b32a11bf29673db361196063e'),('4e0d5e38ab9c49f9aac800d56faaaa62','b773189b32a11bf29673db361196063e'),('5ec9cf42c9be42c8bf5fe80becaa0b81','b773189b32a11bf29673db361196063e'),('602a55cc3cad46119ecf1cc2b3711e1d','b773189b32a11bf29673db361196063e'),('a2d2cb4268b9464e927ee5dde0f5f6a1','b773189b32a11bf29673db361196063e'),('afcda114c6a74bd0af2d4689bc3e291c','b773189b32a11bf29673db361196063e'),('bc61847f6157470aa5f43357319620e4','b773189b32a11bf29673db361196063e'),('ddf1ebba0d8d47adb854316a6fd734da','b773189b32a11bf29673db361196063e'),('de6fc3b200e146b298afcff2c3e37da5','b773189b32a11bf29673db361196063e'),('perm:20a87a981e9f78e9b850a3106a2057a8','b773189b32a11bf29673db361196063e'),('perm:2d496514872f9ade33711583b728f652','b773189b32a11bf29673db361196063e'),('perm:833e3c79a556eaceb3deb24185051a02','b773189b32a11bf29673db361196063e'),('perm:849f4797aa3f39bf5a3636264ee2dfa2','b773189b32a11bf29673db361196063e'),('perm:a956e72a5b417714038e7059cc358569','b773189b32a11bf29673db361196063e'),('perm:da6eb1b3caf5c4f0c63800a9f2ca2c45','b773189b32a11bf29673db361196063e'),('perm:dd6f52e4b2ba6ae28784e920ce966ce5','b773189b32a11bf29673db361196063e'),('perm:f6596f12d9475b93277f6652cf34a5f9','b773189b32a11bf29673db361196063e'),('perm:fbebd27a26bdf7509e5398f1cebfdf1d','b773189b32a11bf29673db361196063e'),('11f53ad0e5d74271acc3a54ab49fcf8f','d8cd106fb20ac9d83f757de063853ea6'),('2143e3e0ea3b4ca8a1363705e76afbbd','d8cd106fb20ac9d83f757de063853ea6'),('2604a737963942f6aef116217f7f2e89','d8cd106fb20ac9d83f757de063853ea6'),('3b3fdf57d0144ba2b35ddbb04b205f52','d8cd106fb20ac9d83f757de063853ea6'),('5ec9cf42c9be42c8bf5fe80becaa0b81','d8cd106fb20ac9d83f757de063853ea6'),('a2d2cb4268b9464e927ee5dde0f5f6a1','d8cd106fb20ac9d83f757de063853ea6'),('afcda114c6a74bd0af2d4689bc3e291c','d8cd106fb20ac9d83f757de063853ea6'),('bc61847f6157470aa5f43357319620e4','d8cd106fb20ac9d83f757de063853ea6'),('f56084e422ad47bd9ec6db947d0103b8','d8cd106fb20ac9d83f757de063853ea6'),('perm:20a87a981e9f78e9b850a3106a2057a8','d8cd106fb20ac9d83f757de063853ea6'),('perm:25f4aeedba709f796bd5cd1c92b251ce','d8cd106fb20ac9d83f757de063853ea6'),('perm:2b62580790ab33417ddb07f6c94ac4ac','d8cd106fb20ac9d83f757de063853ea6'),('perm:2d496514872f9ade33711583b728f652','d8cd106fb20ac9d83f757de063853ea6'),('perm:a956e72a5b417714038e7059cc358569','d8cd106fb20ac9d83f757de063853ea6'),('perm:b7d6622ebcadcc5f9031ebd512b20194','d8cd106fb20ac9d83f757de063853ea6'),('perm:dd6f52e4b2ba6ae28784e920ce966ce5','d8cd106fb20ac9d83f757de063853ea6'),('perm:f6596f12d9475b93277f6652cf34a5f9','d8cd106fb20ac9d83f757de063853ea6'),('11f53ad0e5d74271acc3a54ab49fcf8f','eb7ffe63b8460b9b58fa20cbb0509872'),('5ec9cf42c9be42c8bf5fe80becaa0b81','eb7ffe63b8460b9b58fa20cbb0509872'),('a2d2cb4268b9464e927ee5dde0f5f6a1','eb7ffe63b8460b9b58fa20cbb0509872'),('bc61847f6157470aa5f43357319620e4','eb7ffe63b8460b9b58fa20cbb0509872'),('perm:2d496514872f9ade33711583b728f652','eb7ffe63b8460b9b58fa20cbb0509872'),('perm:4751008a56886a7b5688b66071afd61c','eb7ffe63b8460b9b58fa20cbb0509872'),('perm:a956e72a5b417714038e7059cc358569','eb7ffe63b8460b9b58fa20cbb0509872'),('perm:f6596f12d9475b93277f6652cf34a5f9','eb7ffe63b8460b9b58fa20cbb0509872'),('11f53ad0e5d74271acc3a54ab49fcf8f','f123e67774a97eea6b60e50c9154db09'),('14c97e8e22114ed39311c552a458bb99','f123e67774a97eea6b60e50c9154db09'),('2143e3e0ea3b4ca8a1363705e76afbbd','f123e67774a97eea6b60e50c9154db09'),('2604a737963942f6aef116217f7f2e89','f123e67774a97eea6b60e50c9154db09'),('3b3fdf57d0144ba2b35ddbb04b205f52','f123e67774a97eea6b60e50c9154db09'),('445c003a63e7470ca207a81395237b90','f123e67774a97eea6b60e50c9154db09'),('4e0d5e38ab9c49f9aac800d56faaaa62','f123e67774a97eea6b60e50c9154db09'),('5ec9cf42c9be42c8bf5fe80becaa0b81','f123e67774a97eea6b60e50c9154db09'),('6005aa08f0654ba7a472ed141f0ac2f4','f123e67774a97eea6b60e50c9154db09'),('602a55cc3cad46119ecf1cc2b3711e1d','f123e67774a97eea6b60e50c9154db09'),('661134052c5940bfa7352631d111a2b0','f123e67774a97eea6b60e50c9154db09'),('7686bfb566964a2b93b1c076f825cca6','f123e67774a97eea6b60e50c9154db09'),('9b8f6be42458c130ce6ecc6691305a3e','f123e67774a97eea6b60e50c9154db09'),('a2d2cb4268b9464e927ee5dde0f5f6a1','f123e67774a97eea6b60e50c9154db09'),('afcda114c6a74bd0af2d4689bc3e291c','f123e67774a97eea6b60e50c9154db09'),('b154bfe0d1794d45995b43f64736ebeb','f123e67774a97eea6b60e50c9154db09'),('bc61847f6157470aa5f43357319620e4','f123e67774a97eea6b60e50c9154db09'),('d614ef76633f430f87d6a106a18c5456','f123e67774a97eea6b60e50c9154db09'),('dd93e97155474881acfdcd85e1e82a1d','f123e67774a97eea6b60e50c9154db09'),('ddf1ebba0d8d47adb854316a6fd734da','f123e67774a97eea6b60e50c9154db09'),('de6fc3b200e146b298afcff2c3e37da5','f123e67774a97eea6b60e50c9154db09'),('f56084e422ad47bd9ec6db947d0103b8','f123e67774a97eea6b60e50c9154db09'),('perm:20a87a981e9f78e9b850a3106a2057a8','f123e67774a97eea6b60e50c9154db09'),('perm:25f4aeedba709f796bd5cd1c92b251ce','f123e67774a97eea6b60e50c9154db09'),('perm:2b62580790ab33417ddb07f6c94ac4ac','f123e67774a97eea6b60e50c9154db09'),('perm:2d496514872f9ade33711583b728f652','f123e67774a97eea6b60e50c9154db09'),('perm:4751008a56886a7b5688b66071afd61c','f123e67774a97eea6b60e50c9154db09'),('perm:79052a820e9acb1bf9719fe67058bafe','f123e67774a97eea6b60e50c9154db09'),('perm:833e3c79a556eaceb3deb24185051a02','f123e67774a97eea6b60e50c9154db09'),('perm:849f4797aa3f39bf5a3636264ee2dfa2','f123e67774a97eea6b60e50c9154db09'),('perm:8739478c38e9b3a4417262fb73249558','f123e67774a97eea6b60e50c9154db09'),('perm:898e9cb68932bf5ce5528d85178efaa6','f123e67774a97eea6b60e50c9154db09'),('perm:a956e72a5b417714038e7059cc358569','f123e67774a97eea6b60e50c9154db09'),('perm:b7d6622ebcadcc5f9031ebd512b20194','f123e67774a97eea6b60e50c9154db09'),('perm:da6eb1b3caf5c4f0c63800a9f2ca2c45','f123e67774a97eea6b60e50c9154db09'),('perm:dd6f52e4b2ba6ae28784e920ce966ce5','f123e67774a97eea6b60e50c9154db09'),('perm:df76e87fe9ac561770cf9d3146cb6034','f123e67774a97eea6b60e50c9154db09'),('perm:e5000e2b3ee76adcbe28afc5869191c9','f123e67774a97eea6b60e50c9154db09'),('perm:e99fb6d438716a8e0d05a035c33d7f81','f123e67774a97eea6b60e50c9154db09'),('perm:f6596f12d9475b93277f6652cf34a5f9','f123e67774a97eea6b60e50c9154db09'),('perm:fbebd27a26bdf7509e5398f1cebfdf1d','f123e67774a97eea6b60e50c9154db09'),('11f53ad0e5d74271acc3a54ab49fcf8f','f5e801bda028c0bbbe0191886cbf96ec'),('14c97e8e22114ed39311c552a458bb99','f5e801bda028c0bbbe0191886cbf96ec'),('5ec9cf42c9be42c8bf5fe80becaa0b81','f5e801bda028c0bbbe0191886cbf96ec'),('661134052c5940bfa7352631d111a2b0','f5e801bda028c0bbbe0191886cbf96ec'),('a2d2cb4268b9464e927ee5dde0f5f6a1','f5e801bda028c0bbbe0191886cbf96ec'),('afcda114c6a74bd0af2d4689bc3e291c','f5e801bda028c0bbbe0191886cbf96ec'),('bc61847f6157470aa5f43357319620e4','f5e801bda028c0bbbe0191886cbf96ec'),('d614ef76633f430f87d6a106a18c5456','f5e801bda028c0bbbe0191886cbf96ec'),('perm:20a87a981e9f78e9b850a3106a2057a8','f5e801bda028c0bbbe0191886cbf96ec'),('perm:2d496514872f9ade33711583b728f652','f5e801bda028c0bbbe0191886cbf96ec'),('perm:833e3c79a556eaceb3deb24185051a02','f5e801bda028c0bbbe0191886cbf96ec'),('perm:a956e72a5b417714038e7059cc358569','f5e801bda028c0bbbe0191886cbf96ec'),('perm:dd6f52e4b2ba6ae28784e920ce966ce5','f5e801bda028c0bbbe0191886cbf96ec'),('perm:f6596f12d9475b93277f6652cf34a5f9','f5e801bda028c0bbbe0191886cbf96ec');
/*!40000 ALTER TABLE `role_resource` ENABLE KEYS */;
UNLOCK TABLES;

--
-- Table structure for table `service_api`
--

DROP TABLE IF EXISTS `service_api`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `service_api` (
  `id` bigint NOT NULL,
  `api_id` varchar(64) NOT NULL COMMENT 'apiId',
  `api_name` varchar(100) NOT NULL COMMENT 'api名称',
  `service_id` varchar(64) NOT NULL COMMENT '所属服务Id',
  `parent_id` varchar(64) DEFAULT NULL COMMENT '父节点Id',
  `type` varchar(10) DEFAULT NULL COMMENT 'api类型 http dubbo',
  `method` varchar(100) DEFAULT NULL COMMENT 'api对应的方法 http对应方法名 dubbo对应接口方法名',
  `resource_path` varchar(256) DEFAULT NULL COMMENT 'api信息http对应的url dubbo对应服务名',
  `description` varchar(256) DEFAULT NULL COMMENT '接口描述',
  `api_type` int DEFAULT '1' COMMENT '0 目录 1 api',
  `status` int NOT NULL DEFAULT '1' COMMENT '维护状态 1 开发中 2 已完成 3 已废弃',
  `request_parameter` text COMMENT '请求参数',
  `response_parameter` text COMMENT '响应参数',
  `create_time` bigint NOT NULL COMMENT '创建时间',
  `update_time` bigint DEFAULT NULL COMMENT '修改时间',
  `body_class` varchar(50) DEFAULT NULL COMMENT '请求体类名',
  `result_class` varchar(50) DEFAULT NULL COMMENT '请求响应结果类名',
  `class_name` varchar(50) DEFAULT NULL COMMENT '文件类名',
  `class_method` varchar(50) DEFAULT NULL COMMENT '文件方法名,如果文件类名相同则方法再同一个类文件中',
  `header` varchar(1000) DEFAULT NULL COMMENT 'http请求的Header',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_api_id` (`api_id`),
  KEY `idx_service_id` (`service_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Dumping data for table `service_api`
--

LOCK TABLES `service_api` WRITE;
/*!40000 ALTER TABLE `service_api` DISABLE KEYS */;
INSERT INTO `service_api` VALUES (2133958519928651778,'5754e1d890a040e59643946d60527fbd','hello','db1734070f864206821a8b0ce3b6ccfe',NULL,'http','GET','/hello',NULL,1,1,'[]','[{\"paramKey\":\"code\",\"type\":\"String\",\"description\":\"错误码\",\"objectName\":\"String\",\"children\":[],\"required\":true},{\"paramKey\":\"message\",\"type\":\"String\",\"description\":\"错误描述\",\"objectName\":\"String\",\"children\":[],\"required\":true},{\"paramKey\":\"data\",\"type\":\"Object\",\"description\":\"相应结果\",\"objectName\":\"Object\",\"children\":[],\"required\":false}]',1797610332840,1797610655861,NULL,NULL,NULL,NULL,'{}'),(2133958729723543553,'f6bb660e60404f8691715c56d2c5d483','message','db1734070f864206821a8b0ce3b6ccfe',NULL,'http','POST','/message',NULL,1,1,'[{\"paramKey\":\"name\",\"type\":\"String\",\"position\":\"Body\",\"objectName\":\"String\",\"children\":[],\"required\":false}]','[{\"paramKey\":\"code\",\"type\":\"String\",\"description\":\"错误码\",\"objectName\":\"String\",\"children\":[],\"required\":true},{\"paramKey\":\"message\",\"type\":\"String\",\"description\":\"错误描述\",\"objectName\":\"String\",\"children\":[],\"required\":true},{\"paramKey\":\"data\",\"type\":\"Object\",\"description\":\"相应结果\",\"objectName\":\"Object\",\"children\":[],\"required\":false}]',1797610382860,1797610626595,NULL,NULL,NULL,NULL,'{}');
/*!40000 ALTER TABLE `service_api` ENABLE KEYS */;
UNLOCK TABLES;

--
-- Table structure for table `service_generate`
--

DROP TABLE IF EXISTS `service_generate`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `service_generate` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `generate_id` varchar(64) NOT NULL COMMENT '配置Id',
  `package_name` varchar(100) NOT NULL COMMENT '生成的包路径',
  `group_id` varchar(50) NOT NULL COMMENT 'maven的groupId',
  `artifact_id` varchar(50) NOT NULL COMMENT 'maven的artifactId',
  `version` varchar(50) NOT NULL COMMENT '包的版本号',
  `description` varchar(255) DEFAULT NULL COMMENT '版本描述',
  `service_id` varchar(64) NOT NULL COMMENT '服务Id',
  `create_time` bigint NOT NULL COMMENT '创建时间',
  `update_time` bigint DEFAULT NULL COMMENT '修改时间',
  PRIMARY KEY (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Dumping data for table `service_generate`
--

LOCK TABLES `service_generate` WRITE;
/*!40000 ALTER TABLE `service_generate` DISABLE KEYS */;
/*!40000 ALTER TABLE `service_generate` ENABLE KEYS */;
UNLOCK TABLES;

--
-- Table structure for table `space`
--

DROP TABLE IF EXISTS `space`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `space` (
  `id` bigint unsigned NOT NULL AUTO_INCREMENT,
  `space_id` varchar(64) NOT NULL COMMENT '空间ID',
  `space_name` varchar(50) DEFAULT NULL COMMENT '空间名称',
  `description` varchar(256) DEFAULT NULL COMMENT '空间描述',
  `user_id` varchar(64) DEFAULT NULL COMMENT '用户ID',
  `create_time` bigint NOT NULL COMMENT '创建时间',
  `update_time` bigint DEFAULT NULL COMMENT '修改时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_space_id` (`space_id`)
) ENGINE=InnoDB AUTO_INCREMENT=2133462421606330370 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Dumping data for table `space`
--

LOCK TABLES `space` WRITE;
/*!40000 ALTER TABLE `space` DISABLE KEYS */;
INSERT INTO `space` VALUES (2133148101773123586,'97fd56a58b824582855243366b887e2b','测试空间','1111','d595a3d55b4e47978dd25cb8acb3e753',1797417114090,1797417114090),(2133419483174137857,'d03f6cf3d25445ff8f10076d7018a20d','刚刚嘎嘎','2222','d595a3d55b4e47978dd25cb8acb3e753',1797481816460,1797481816460),(2133462421606330369,'bd9c802452db44a3842777d36991a1e5','古月澜空间','1111','d595a3d55b4e47978dd25cb8acb3e753',1797492053782,1798196540280);
/*!40000 ALTER TABLE `space` ENABLE KEYS */;
UNLOCK TABLES;

--
-- Table structure for table `sub_dispatch_log`
--

DROP TABLE IF EXISTS `sub_dispatch_log`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `sub_dispatch_log` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `sub_task_id` varchar(64) NOT NULL COMMENT '子任务Id',
  `sub_task_name` varchar(100) DEFAULT NULL COMMENT '子任务名称',
  `execute_id` varchar(64) NOT NULL COMMENT '具体任务的Id',
  `execute_param` varchar(500) DEFAULT NULL COMMENT '运行参数',
  `status` int NOT NULL DEFAULT '1' COMMENT '子任务状态',
  `log_id` varchar(100) NOT NULL COMMENT '执行记录Id',
  `client_ip` varchar(45) DEFAULT NULL COMMENT 'client的ip',
  `execute_type` varchar(10) DEFAULT NULL COMMENT '客户端执行 IP',
  `update_time` bigint NOT NULL COMMENT '修改时间',
  `create_time` bigint NOT NULL COMMENT '创建时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_log_execute` (`log_id`,`execute_id`)
) ENGINE=InnoDB AUTO_INCREMENT=2136391361232744450 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Dumping data for table `sub_dispatch_log`
--

LOCK TABLES `sub_dispatch_log` WRITE;
/*!40000 ALTER TABLE `sub_dispatch_log` DISABLE KEYS */;
/*!40000 ALTER TABLE `sub_dispatch_log` ENABLE KEYS */;
UNLOCK TABLES;

--
-- Table structure for table `system_config`
--

DROP TABLE IF EXISTS `system_config`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `system_config` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `config_id` varchar(100) NOT NULL COMMENT '配置ID',
  `config_name` varchar(100) NOT NULL COMMENT '配置名称',
  `parent_id` varchar(100) DEFAULT NULL COMMENT '父节点Id',
  `type` int DEFAULT NULL COMMENT '配置类型',
  `config_detail` text COMMENT '配置详情',
  `sort` int DEFAULT NULL COMMENT '排序',
  `create_time` bigint NOT NULL COMMENT '创建时间',
  `update_time` bigint DEFAULT NULL COMMENT '修改时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_config_name` (`config_name`)
) ENGINE=InnoDB AUTO_INCREMENT=2134213734221242370 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Dumping data for table `system_config`
--

LOCK TABLES `system_config` WRITE;
/*!40000 ALTER TABLE `system_config` DISABLE KEYS */;
/*!40000 ALTER TABLE `system_config` ENABLE KEYS */;
UNLOCK TABLES;

--
-- Table structure for table `task_info`
--

DROP TABLE IF EXISTS `task_info`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `task_info` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `task_id` varchar(100) NOT NULL COMMENT '任务ID',
  `user_id` varchar(100) DEFAULT NULL COMMENT '创建者ID',
  `service_id` varchar(100) DEFAULT NULL COMMENT '服务Id',
  `test_case_id` varchar(100) DEFAULT NULL COMMENT '测试集Id',
  `task_name` varchar(100) NOT NULL COMMENT '任务名称',
  `description` varchar(100) DEFAULT NULL COMMENT '任务描述',
  `task_config` varchar(2000) DEFAULT NULL COMMENT '任务执行参数',
  `machines` varchar(100) DEFAULT NULL COMMENT '执行机器列表',
  `create_time` bigint NOT NULL COMMENT '创建时间',
  `update_time` bigint DEFAULT NULL COMMENT '更新时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_task_id` (`task_id`),
  KEY `idx_service_id` (`service_id`)
) ENGINE=InnoDB AUTO_INCREMENT=2133947606202843138 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Dumping data for table `task_info`
--

LOCK TABLES `task_info` WRITE;
/*!40000 ALTER TABLE `task_info` DISABLE KEYS */;
INSERT INTO `task_info` VALUES (2133947606202843137,'ef4a89276f4c480490c6a5b727bdde2b','d595a3d55b4e47978dd25cb8acb3e753','db1734070f864206821a8b0ce3b6ccfe','c7a057031c1d493e9c4a0cb8a331e456','windy-demo功能测试集','','{\n   \"name\": \"古月澜\",\n   \"host\": \"http://localhost:10001\"\n}','[]',1797607730805,1797855816722);
/*!40000 ALTER TABLE `task_info` ENABLE KEYS */;
UNLOCK TABLES;

--
-- Table structure for table `task_record`
--

DROP TABLE IF EXISTS `task_record`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `task_record` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `record_id` varchar(64) NOT NULL DEFAULT '' COMMENT '任务记录ID',
  `task_id` varchar(64) NOT NULL DEFAULT '' COMMENT '任务ID',
  `test_case_id` varchar(64) NOT NULL DEFAULT '' COMMENT '测试集Id',
  `status` int NOT NULL DEFAULT '1' COMMENT '执行状态',
  `task_name` varchar(100) NOT NULL COMMENT '任务名称',
  `task_config` varchar(2000) DEFAULT NULL COMMENT '任务执行参数',
  `machines` varchar(100) DEFAULT NULL COMMENT '执行机器列表',
  `create_time` bigint NOT NULL COMMENT '创建时间',
  `update_time` bigint DEFAULT NULL COMMENT '更新时间',
  `trigger_id` varchar(64) DEFAULT NULL COMMENT '任务触发源ID',
  `percent` int DEFAULT NULL COMMENT '任务执行百分比',
  `type` int DEFAULT '1' COMMENT '记录类型: 1 用例任务  2 临时任务',
  `execute_user` varchar(64) DEFAULT '' COMMENT '任务执行人',
  `user_id` varchar(64) DEFAULT NULL COMMENT '执行人ID',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_record_id` (`record_id`),
  KEY `idx_task_id` (`task_id`),
  KEY `idx_trigger_id` (`trigger_id`),
  KEY `idx_user_type_update` (`user_id`,`type`,`update_time`),
  KEY `idx_create_time` (`create_time`)
) ENGINE=InnoDB AUTO_INCREMENT=2136391361178218499 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Dumping data for table `task_record`
--

LOCK TABLES `task_record` WRITE;
/*!40000 ALTER TABLE `task_record` DISABLE KEYS */;
INSERT INTO `task_record` VALUES (2134960863213060097,'42c4924a098e4b9b9534434df984343b','ef4a89276f4c480490c6a5b727bdde2b','c7a057031c1d493e9c4a0cb8a331e456',2,'windy-demo功能测试集',NULL,'[]',1797849310101,1797849310237,'555ca12b860c4ab5980b6521515db051',0,1,'',''),(2134985679706120194,'dd3e041b1aeb4bf7a9b9e09ae0861986','ef4a89276f4c480490c6a5b727bdde2b','c7a057031c1d493e9c4a0cb8a331e456',2,'windy-demo功能测试集',NULL,'[]',1797855226815,1797855226942,'43cd9baf52c341fb9e8385aca2c5d660',0,1,'',''),(2134988232346910721,'562503444a184f5f8b862fca430a5575','ef4a89276f4c480490c6a5b727bdde2b','c7a057031c1d493e9c4a0cb8a331e456',1,'windy-demo功能测试集','{\n   \"name\": \"古月澜\",\n   \"host\": \"http://localhost:10001\"\n}','[]',1797855835412,1797855835440,'d6f6f805c5bf489282b517e8e81889b3',100,1,'','');
/*!40000 ALTER TABLE `task_record` ENABLE KEYS */;
UNLOCK TABLES;

--
-- Table structure for table `test_case`
--

DROP TABLE IF EXISTS `test_case`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `test_case` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `test_case_id` varchar(64) NOT NULL COMMENT '用例集id',
  `author` varchar(100) DEFAULT NULL COMMENT '创建人',
  `service_id` varchar(64) DEFAULT NULL COMMENT '服务Id',
  `test_case_name` varchar(100) DEFAULT NULL COMMENT '用例集名称',
  `description` varchar(100) DEFAULT NULL COMMENT '用例集描述',
  `user_id` varchar(64) DEFAULT NULL COMMENT '创建人ID',
  `create_time` bigint NOT NULL COMMENT '创建时间',
  `update_time` bigint DEFAULT NULL COMMENT '更新时间',
  `case_type` int DEFAULT '1' COMMENT '测试集类型',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_test_case_id` (`test_case_id`),
  KEY `idx_service_id` (`service_id`)
) ENGINE=InnoDB AUTO_INCREMENT=2133838896243695619 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Dumping data for table `test_case`
--

LOCK TABLES `test_case` WRITE;
/*!40000 ALTER TABLE `test_case` DISABLE KEYS */;
INSERT INTO `test_case` VALUES (2133838896243695618,'c7a057031c1d493e9c4a0cb8a331e456',NULL,'db1734070f864206821a8b0ce3b6ccfe','windy-demo 测试集','测试用例集','d595a3d55b4e47978dd25cb8acb3e753',1797581812328,1797768130414,1);
/*!40000 ALTER TABLE `test_case` ENABLE KEYS */;
UNLOCK TABLES;

--
-- Table structure for table `test_case_config`
--

DROP TABLE IF EXISTS `test_case_config`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `test_case_config` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `config_id` varchar(100) DEFAULT NULL COMMENT '配置ID',
  `union_id` varchar(100) DEFAULT NULL COMMENT '关联Id',
  `parent_id` varchar(100) DEFAULT NULL COMMENT '父节点Id',
  `type` int DEFAULT NULL COMMENT '节点类型',
  `param_key` varchar(100) DEFAULT NULL COMMENT '参数key',
  `param_type` varchar(100) DEFAULT NULL COMMENT '参数类型',
  `param_value` varchar(1000) DEFAULT NULL COMMENT '参数值',
  `description` varchar(100) DEFAULT NULL COMMENT '参数描述',
  `sort_order` int DEFAULT NULL COMMENT '排序',
  `create_time` bigint NOT NULL COMMENT '创建时间',
  `update_time` bigint DEFAULT NULL COMMENT '更新时间',
  PRIMARY KEY (`id`),
  KEY `idx_union_id` (`union_id`),
  KEY `idx_config_id` (`config_id`)
) ENGINE=InnoDB AUTO_INCREMENT=2134303269093404674 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Dumping data for table `test_case_config`
--

LOCK TABLES `test_case_config` WRITE;
/*!40000 ALTER TABLE `test_case_config` DISABLE KEYS */;
INSERT INTO `test_case_config` VALUES (2133862337143435265,'6fcdb4baffad4b0bae85d281007b6d38','c7a057031c1d493e9c4a0cb8a331e456',NULL,NULL,'name','String','古月澜',NULL,0,1797587401076,1797587401076),(2134303269093404673,'3398cfbdf4c64243af209d9dcffc2f6d','c7a057031c1d493e9c4a0cb8a331e456',NULL,NULL,'host','String','http://localhost:10001',NULL,0,1797692527445,1797692527445);
/*!40000 ALTER TABLE `test_case_config` ENABLE KEYS */;
UNLOCK TABLES;

--
-- Table structure for table `user`
--

DROP TABLE IF EXISTS `user`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `user` (
  `id` bigint NOT NULL AUTO_INCREMENT COMMENT 'Primary key, auto-incremented',
  `user_id` varchar(64) NOT NULL COMMENT '用户ID',
  `user_name` varchar(255) NOT NULL COMMENT '用户名称',
  `nick_name` varchar(255) DEFAULT NULL COMMENT '用户昵称',
  `password` varchar(255) NOT NULL COMMENT '用户密码',
  `salt` varchar(255) DEFAULT NULL COMMENT '密码加密盐',
  `password_reset_required` tinyint NOT NULL DEFAULT '0' COMMENT '登录后是否需要重置密码 1 是 0 否',
  `status` tinyint NOT NULL DEFAULT '1' COMMENT '用户状态 1 正常 0 冻结',
  `create_time` bigint NOT NULL COMMENT '创建时间',
  `update_time` bigint NOT NULL COMMENT '修改时间',
  `group_id` varchar(64) DEFAULT NULL COMMENT '群组ID',
  `password_update_time` bigint DEFAULT NULL COMMENT '密码最后修改时间',
  `last_login_time` bigint DEFAULT NULL COMMENT '最后登录时间',
  `last_login_ip` varchar(64) DEFAULT NULL COMMENT '最后登录IP',
  `lock_until` bigint DEFAULT NULL COMMENT '账号锁定截止时间',
  `password_expire_time` bigint DEFAULT NULL COMMENT '临时密码过期时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_user_id` (`user_id`),
  UNIQUE KEY `uk_user_name` (`user_name`)
) ENGINE=InnoDB AUTO_INCREMENT=2133447392001630211 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='用户表';
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Dumping data for table `user`
--

LOCK TABLES `user` WRITE;
/*!40000 ALTER TABLE `user` DISABLE KEYS */;
INSERT INTO `user` VALUES (1,'d595a3d55b4e47978dd25cb8acb3e753','windy','古月澜','$2a$10$Yurw0O0BMrweplFEaKIawOoFfL5VGwYsvJtKxoq.n5wGCO6J8xhme',NULL,1,1,1734488863245,1798196540282,'6af9723bf78445b1a2c2948bc04d97c8',1734488863245,NULL,NULL,NULL,NULL);
/*!40000 ALTER TABLE `user` ENABLE KEYS */;
UNLOCK TABLES;

--
-- Table structure for table `user_identity`
--

DROP TABLE IF EXISTS `user_identity`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `user_identity` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `user_id` varchar(64) NOT NULL COMMENT '平台用户ID',
  `provider_type` varchar(32) NOT NULL COMMENT '认证类型 OIDC/CAS/LDAP',
  `provider_id` varchar(128) NOT NULL COMMENT '提供商标识',
  `external_id` varchar(255) NOT NULL COMMENT '外部身份唯一标识',
  `display_name` varchar(255) DEFAULT NULL COMMENT '外部身份展示名称',
  `create_time` bigint NOT NULL COMMENT '创建时间戳(毫秒)',
  `update_time` bigint DEFAULT NULL COMMENT '更新时间戳(毫秒)',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_user_identity_external` (`provider_id`,`external_id`),
  KEY `idx_user_identity_user_id` (`user_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='外部身份绑定';
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Dumping data for table `user_identity`
--

LOCK TABLES `user_identity` WRITE;
/*!40000 ALTER TABLE `user_identity` DISABLE KEYS */;
/*!40000 ALTER TABLE `user_identity` ENABLE KEYS */;
UNLOCK TABLES;

--
-- Table structure for table `user_password_history`
--

DROP TABLE IF EXISTS `user_password_history`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `user_password_history` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `user_id` varchar(64) NOT NULL COMMENT '用户ID',
  `password_hash` varchar(255) NOT NULL COMMENT '历史密码BCrypt摘要',
  `create_time` bigint NOT NULL COMMENT '创建时间戳(毫秒)',
  PRIMARY KEY (`id`),
  KEY `idx_pwd_history_user_time` (`user_id`,`create_time`)
) ENGINE=InnoDB AUTO_INCREMENT=2134289113048940547 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='用户历史密码';
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Dumping data for table `user_password_history`
--

LOCK TABLES `user_password_history` WRITE;
/*!40000 ALTER TABLE `user_password_history` DISABLE KEYS */;
/*!40000 ALTER TABLE `user_password_history` ENABLE KEYS */;
UNLOCK TABLES;

--
-- Table structure for table `user_role`
--

DROP TABLE IF EXISTS `user_role`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `user_role` (
  `user_id` varchar(64) NOT NULL DEFAULT '' COMMENT '用户ID',
  `role_id` varchar(64) NOT NULL DEFAULT '' COMMENT '角色ID',
  PRIMARY KEY (`user_id`,`role_id`),
  KEY `idx_role_id` (`role_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='用户角色关联表';
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Dumping data for table `user_role`
--

LOCK TABLES `user_role` WRITE;
/*!40000 ALTER TABLE `user_role` DISABLE KEYS */;
INSERT INTO `user_role` VALUES ('6af9723bf78445b1a2c2948bc04d97c8','02e7cf719d46d74ab38c30bb23d1b052'),('d595a3d55b4e47978dd25cb8acb3e753','f123e67774a97eea6b60e50c9154db09');
/*!40000 ALTER TABLE `user_role` ENABLE KEYS */;
UNLOCK TABLES;

--
-- Table structure for table `webhook_delivery`
--

DROP TABLE IF EXISTS `webhook_delivery`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `webhook_delivery` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `delivery_id` varchar(128) NOT NULL COMMENT '平台投递唯一ID',
  `platform` varchar(32) NOT NULL DEFAULT '' COMMENT 'Git平台 github/gitlab/gitea',
  `event_type` varchar(64) DEFAULT NULL COMMENT '事件类型',
  `status` varchar(32) DEFAULT NULL COMMENT '处理状态 RECEIVED/PROCESSED/FAILED',
  `message` varchar(512) DEFAULT NULL COMMENT '处理结果说明',
  `create_time` bigint NOT NULL COMMENT '创建时间戳(毫秒)',
  `update_time` bigint DEFAULT NULL COMMENT '更新时间戳(毫秒)',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_platform_delivery` (`platform`,`delivery_id`),
  KEY `idx_delivery_create_time` (`create_time`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='Webhook投递去重记录';
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Dumping data for table `webhook_delivery`
--

LOCK TABLES `webhook_delivery` WRITE;
/*!40000 ALTER TABLE `webhook_delivery` DISABLE KEYS */;
/*!40000 ALTER TABLE `webhook_delivery` ENABLE KEYS */;
UNLOCK TABLES;

--
-- Table structure for table `windy_group`
--

DROP TABLE IF EXISTS `windy_group`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `windy_group` (
  `id` bigint NOT NULL AUTO_INCREMENT COMMENT 'Primary key, auto-incremented',
  `group_id` varchar(64) NOT NULL COMMENT '组织ID',
  `group_name` varchar(255) NOT NULL COMMENT '组织名称',
  `description` varchar(1024) DEFAULT NULL COMMENT '组织描述',
  `create_time` bigint NOT NULL COMMENT '创建时间',
  `update_time` bigint NOT NULL COMMENT '修改时间',
  `parent_id` varchar(64) DEFAULT NULL COMMENT '父组织id',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_group_id` (`group_id`)
) ENGINE=InnoDB AUTO_INCREMENT=2133447190821838851 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='组织表';
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Dumping data for table `windy_group`
--

LOCK TABLES `windy_group` WRITE;
/*!40000 ALTER TABLE `windy_group` DISABLE KEYS */;
INSERT INTO `windy_group` VALUES (1,'6af9723bf78445b1a2c2948bc04d97c8','默认组织',NULL,1724926244041,1734488795970,NULL);
/*!40000 ALTER TABLE `windy_group` ENABLE KEYS */;
UNLOCK TABLES;

--
-- Table structure for table `work_task`
--

DROP TABLE IF EXISTS `work_task`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `work_task` (
  `id` bigint unsigned NOT NULL AUTO_INCREMENT,
  `task_id` varchar(64) NOT NULL COMMENT '工作项ID',
  `task_name` varchar(50) DEFAULT NULL COMMENT '工作项名称',
  `description` varchar(256) DEFAULT NULL COMMENT '工作项描述',
  `related_id` varchar(64) DEFAULT NULL COMMENT '关联需求、任务ID',
  `related_type` int DEFAULT NULL COMMENT '关联类型(需求、缺陷)',
  `creator` varchar(64) DEFAULT NULL COMMENT '创建人ID',
  `create_time` bigint NOT NULL COMMENT '创建时间',
  `update_time` bigint DEFAULT NULL COMMENT '修改时间',
  `status` int NOT NULL DEFAULT '1' COMMENT '工作项状态',
  `workload` int DEFAULT NULL COMMENT '工作量(人日)',
  `complete_time` bigint DEFAULT NULL COMMENT '完成时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_task_id` (`task_id`),
  KEY `idx_creator_status` (`creator`,`status`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Dumping data for table `work_task`
--

LOCK TABLES `work_task` WRITE;
/*!40000 ALTER TABLE `work_task` DISABLE KEYS */;
/*!40000 ALTER TABLE `work_task` ENABLE KEYS */;
UNLOCK TABLES;
/*!40103 SET TIME_ZONE=@OLD_TIME_ZONE */;

/*!40101 SET SQL_MODE=@OLD_SQL_MODE */;
/*!40014 SET FOREIGN_KEY_CHECKS=@OLD_FOREIGN_KEY_CHECKS */;
/*!40014 SET UNIQUE_CHECKS=@OLD_UNIQUE_CHECKS */;
/*!40101 SET CHARACTER_SET_CLIENT=@OLD_CHARACTER_SET_CLIENT */;
/*!40101 SET CHARACTER_SET_RESULTS=@OLD_CHARACTER_SET_RESULTS */;
/*!40101 SET COLLATION_CONNECTION=@OLD_COLLATION_CONNECTION */;
/*!40111 SET SQL_NOTES=@OLD_SQL_NOTES */;

-- Dump completed on 2026-12-25 19:09:51
