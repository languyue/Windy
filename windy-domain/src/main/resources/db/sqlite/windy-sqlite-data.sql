-- 由 shell/tools/gen_sqlite_schema.py 从 sql/windy.sql 生成，请勿手工修改
-- 仅保留开箱可用所需的最小种子数据，重复执行安全（INSERT OR IGNORE）

INSERT OR IGNORE INTO `build_tool` (`id`, `tool_id`, `name`, `type`, `install_path`, `description`, `create_time`, `update_time`, `build_config`) VALUES
(1,'44dd1c32dba94680823838d8475edf49','openjdk-11','Java','/usr/local/openjdk-11',NULL,1731552526809,1731552526809,NULL),
(2,'dbce81f924584ea7a609d739fdd90419','mvn-3.8.8','Maven','/opt/windy-client/maven',NULL,1731649152143,1734933608239,'');
INSERT OR IGNORE INTO `business_status` (`id`, `status_name`, `type`, `sort`, `status_value`, `status_color`, `operate_type`) VALUES
(1,'待接受','DEMAND',1,1,'#909399',1),
(2,'已接受','DEMAND',2,2,'#409EFF',1),
(3,'研发中','DEMAND',3,3,'#22d3ee',1),
(4,'待验收','DEMAND',4,4,'#E6A23C',1),
(5,'已发布','DEMAND',5,5,'#67C23A',1),
(6,'已拒绝','DEMAND',8,6,'#F56C6C',3),
(7,'待接受','BUG',1,1,'#E4E7ED',1),
(8,'处理中','BUG',2,2,'#409EFF',1),
(9,'测试中','BUG',3,3,'#409EFF',1),
(10,'测试驳回','BUG',4,4,'#E6A23C',1),
(11,'测试通过','BUG',5,5,'#67C23A',1),
(12,'已发布','BUG',6,6,'#67C23A',2),
(13,'未开始','ITERATION',1,1,'#909399',1),
(14,'进行中','ITERATION',2,2,'#409EFF',1),
(15,'已取消','ITERATION',4,3,'#F56C6C',3),
(16,'已完成','ITERATION',3,4,'#67C23A',2),
(17,'个人定制','DEMAND_TAG',1,1,'#F56C6C',1),
(18,'业务需求','DEMAND_TAG',2,2,'#67C23A',1),
(19,'延期需求','DEMAND_TAG',3,3,'#E6A23C',1),
(20,'待开始','WORK',1,1,NULL,1),
(21,'开发中','WORK',2,2,NULL,1),
(22,'已完成','WORK',3,3,NULL,2),
(23,'暂停','WORK',4,4,NULL,1),
(24,'客户体验','DEMAND_VALUE',1,1,NULL,1),
(25,'功能优化','DEMAND_VALUE',2,2,NULL,1),
(26,'功能修复','DEMAND_VALUE',3,3,NULL,1),
(27,'性能','DEMAND_VALUE',4,4,NULL,1),
(28,'产品稳定性','DEMAND_VALUE',5,5,NULL,1),
(29,'线上问题','BUG_TAG',1,1,'#F56C6C',1),
(30,'性能问题','BUG_TAG',2,2,'#E6A23C',1),
(31,'兼容性','BUG_TAG',3,3,'#409EFF',1),
(32,'安全','BUG_TAG',4,4,'#67C23A',1),
(33,'验收未通过','DEMAND',6,7,'#E6A23C',1),
(34,'已验收','DEMAND',7,8,'#67C23A',2);
INSERT OR IGNORE INTO `execute_point` (`id`, `point_id`, `execute_type`, `feature_id`, `description`, `feature_info`, `compare_define`, `variables`, `test_stage`, `sort_order`, `template_id`, `create_time`, `update_time`) VALUES
(1926167393361588225,'b968e660f78045a89fa049c138e1b2d8',1,'4f50da32ce58404ca0b9a3ff2e90c5f2','hello接口','{"description":"hello接口","headers":{},"invokeType":2,"method":"GET","name":"hello接口","params":[{"description":"request domain address","initData":{"data":"${host}"},"paramKey":"host","position":"Path","type":"String","value":"${host}"}],"service":"${host}/hello"}','null','null',2,0,'81c6894170554959800ae5a9e69015f8',1748069067695,1748069067695),
(1926167592834297857,'a50a100c82dc472d8cf2c2ef94b377e2',1,'b8e92c13c9b64952a44e9dc8c88230c1','message测试接口','{"description":"message测试接口","headers":{},"invokeType":2,"method":"POST","name":"message接口","params":[{"description":"用户名称","initData":{},"paramKey":"name","position":"Body","type":"String","value":"guyuelan"},{"description":"request domain address","initData":{"data":"${host}"},"paramKey":"host","position":"Path","type":"String","value":"${host}"}],"service":"${host}/message"}','null','null',2,0,'1488e0c2186545f49350b2b93ee3f493',1748069115267,1748069115267),
(1926167716813729793,'943b9534d8894dac87ef76115ebe645b',1,'068404ba74554f7faa00999f58ab3f4a','message测试接口','{"description":"message测试接口","headers":{},"invokeType":2,"method":"POST","name":"message接口","params":[{"description":"用户名称","initData":{},"paramKey":"name","position":"Body","type":"String"},{"description":"request domain address","initData":{"data":"${host}"},"paramKey":"host","position":"Path","type":"String","value":"${host}"}],"service":"${host}/message"}','null','null',2,0,'1488e0c2186545f49350b2b93ee3f493',1748069144816,1748069144816);
INSERT OR IGNORE INTO `execute_template` (`id`, `template_id`, `template_type`, `service`, `method`, `name`, `owner`, `description`, `source`, `param`, `invoke_type`, `header`, `related_id`, `create_time`, `update_time`) VALUES
(1,'71a26960299f49c3aa26b687ea2fbdb2',2,NULL,'','for循环','','循环查询',NULL,NULL,NULL,NULL,NULL,1670927202853,1670927202853),
(2,'71a26960299f49c3aa26b687ea2fbdb3',3,NULL,'','if判断','','条件执行',NULL,NULL,NULL,NULL,NULL,1670927202853,1670927202853),
(3,'71a26960299f49c3aa26b687ea2fbdba',4,'com.zj.client.handler.feature.ability.mysql.MysqlFeature','executeQuery','mysql查询','','执行mysql语句',NULL,'[{"defaultValue":{"defaultValue":""},"description":"mysql连接地址","paramKey":"connect","type":"String"},{"defaultValue":{"defaultValue":""},"description":"数据库名称","paramKey":"dbName","type":"String"},{"defaultValue":{"defaultValue":""},"description":"数据库用户","paramKey":"user","type":"String"},{"defaultValue":{"defaultValue":""},"description":"用户密码","paramKey":"password","type":"String"},{"defaultValue":{"defaultValue":""},"description":"执行的sql","paramKey":"sql","type":"String"}]',1,'{}',NULL,1670927202853,1692542168926),
(4,'f18a546c54fe4f70bae3a0b529e46908',4,'com.zj.client.handler.feature.ability.http.HttpFeature','startHttp','Http请求','','简单的http请求',NULL,'[{"defaultValue":{"defaultValue":""},"description":"请求的url","paramKey":"url","type":"String"},{"defaultValue":{"defaultValue":"","range":["GET","POST","PUT","DELETE"]},"description":"请求的Http方法","paramKey":"method","type":"Array"},{"defaultValue":{"defaultValue":""},"description":"http请求的header","paramKey":"headers","type":"Map"},{"defaultValue":{"defaultValue":""},"description":"请求的body内容","paramKey":"body","type":"String"}]',1,NULL,NULL,1671003944283,1675230014305),
(5,'9dcb1e34d902487fa2e5698a14dbb552',4,'com.zj.client.handler.feature.ability.kafka.KafkaFeature','startConsume','kafka消费','','消费kafka消息',NULL,'[{"description":"kafka地址ip:port格式","paramKey":"address","type":"String"},{"description":"kafka消费topic","paramKey":"topic","type":"String"},{"description":"kafka消费群组","paramKey":"group","type":"String"}]',1,NULL,NULL,1673421517596,1673421517596),
(6,'ef4fa4c63cc8488c801590eca36580d4',4,'com.zj.client.handler.feature.ability.kafka.KafkaFeature','produceMessage','发送Kafak消息','','发送kafka消息',NULL,'[{"description":"发送的topic","paramKey":"topic","type":"String"},{"description":"发送消息的key","paramKey":"key","type":"String"},{"description":"发送kafka消息内容","paramKey":"value","type":"String"},{"description":"发送超时时间，单位秒","paramKey":"timeout","type":"Integer"},{"description":"kafka地址格式ip:port","paramKey":"address","type":"String"}]',1,NULL,NULL,1673422627042,1673423118348),
(7,'d9329caeea7340f4bec38d5727e521c8',4,'com.zj.client.handler.feature.ability.redis.RedisFeature','setValue','Redis设置Value','','设置redis值',NULL,'[{"description":"redis实例IP","paramKey":"ip","type":"String"},{"description":"redis实例端口","paramKey":"port","type":"Integer"},{"description":"设置Key","paramKey":"key","type":"String"},{"description":"设置value","paramKey":"value","type":"String"},{"description":"超时时间","paramKey":"timeout","type":"Integer"}]',1,NULL,NULL,1673431790811,1673431790811),
(8,'a145661e75e040d0bb7be75fedf6c60e',4,'com.zj.client.handler.feature.ability.redis.RedisFeature','getValue','获取Redis值','','获取redis值',NULL,'[{"description":"redis实例ip","paramKey":"ip","type":"String"},{"description":"redis实例端口","paramKey":"port","type":"Integer"},{"description":"key","paramKey":"key","type":"String"}]',1,NULL,NULL,1673431883618,1673431883618),
(9,'a145661e75e040d0bb7be75fed678tyh',4,'com.zj.client.handler.feature.ability.wait.WaitInvoker','waitTimeout','等待执行','','等待执行',NULL,'[{"description":"等待时间，单位秒","paramKey":"timeout","type":"Long"}]',1,NULL,NULL,1673431883618,1673431883618),
(10,'71a26960299f49c3aa26b687ea226626',6,NULL,'','js代码段','','自定义动态参数',NULL,NULL,NULL,NULL,NULL,1670927202853,1670927202853),
(11,'71a26960299f49c3aa26b687ea2fbdyy',7,NULL,'','异步线程','','异步执行',NULL,NULL,NULL,NULL,NULL,1670927202853,1670927202853),
(1926166724202328065,'81c6894170554959800ae5a9e69015f8',1,'${host}/hello','GET','hello接口','d738e2841bc041a38cab9d3179dd0434','hello接口',NULL,'[{"description":"request domain address","initData":{"data":"${host}"},"paramKey":"host","position":"Path","type":"String"}]',2,'{}',NULL,1748068908137,1748068908137),
(1926166724202328066,'1488e0c2186545f49350b2b93ee3f493',1,'${host}/message','POST','message接口','d738e2841bc041a38cab9d3179dd0434','message测试接口',NULL,'[{"description":"用户名称","initData":{},"paramKey":"name","position":"Body","type":"String"},{"description":"request domain address","initData":{"data":"${host}"},"paramKey":"host","position":"Path","type":"String"}]',2,'{}',NULL,1748068908138,1748068908138);
INSERT OR IGNORE INTO `node_bind` (`id`, `node_id`, `node_name`, `user_id`, `description`, `create_time`, `update_time`) VALUES
(1,'07db7de5f7df4b7fa570ef9b14af24e9','代码构建','admin','代码构建',1692540580625,1692540580625),
(2,'a13bf21127284a348ae151e78bbecc0c','执行等待','admin','执行等待',1692540629263,1692540629263),
(3,'3dcd3dc023234abc8892001426d1d3ec','部署','admin','代码部署',1692540643877,1692540643877),
(4,'ce78243933964da78c09c9122c043053','用例任务','admin','用例任务测试',1692540667088,1692540667088),
(5,'5851a43339974fa6b9100c7509502a21','人工卡点','admin','人工卡点',1692540686733,1692540686733),
(6,'3884dbd25e974a508554bf575648fa92','合并代码','admin','合并代码',1692540711592,1692540711592),
(7,'7b1c9e4d2f8a4c6e9b3d5a7f1e2c4d68','制品上传','admin','将构建产物上传为制品',1766112000000,1766112000000),
(8,'a1b2c3d4e5f64789a0b1c2d3e4f5a601','PR审核','admin','同步Git平台PR的审核(CR)状态并推进节点',1766400000000,1766400000000),
(9,'a1b2c3d4e5f64789a0b1c2d3e4f5a602','合并PR','admin','在Git平台自动合并PR并按需创建tag与删除源分支',1766400000000,1766400000000);
INSERT OR IGNORE INTO `pipeline` (`id`, `pipeline_id`, `pipeline_name`, `service_id`, `pipeline_type`, `config`, `execute_type`, `pipeline_status`, `template_id`, `template_name`, `scope`, `stage`, `create_time`, `update_time`) VALUES
(1926164053487538178,'e9750851db224383b49a0952d8bf1245','演示开发流水线','d738e2841bc041a38cab9d3179dd0434',3,NULL,1,1,NULL,NULL,'service',NULL,1748068271385,1748068271385),
(1926191554507173890,'4dd645438ba6496590be022af87e662b','演示流水线关联自动测试','d738e2841bc041a38cab9d3179dd0434',3,NULL,1,1,NULL,NULL,'service',NULL,1748074828156,1748074828156);
INSERT OR IGNORE INTO `pipeline_action` (`id`, `action_id`, `action_name`, `node_id`, `action_url`, `param_detail`, `query_url`, `result`, `description`, `execute_type`, `create_time`, `update_time`, `headers`, `query_expression`, `body_type`, `method`, `script`, `definition`, `definition_version`) VALUES
(1,'62a0f23ab666417e9a7116d4e78a70a4','代码构建','07db7de5f7df4b7fa570ef9b14af24e9',NULL,'[{"description":"构建文件相对路径","name":"pomPath","value":"pom.xml"}]',NULL,'[{"compareKey":"status","description":"构建状态","operator":"=","showCompare":false,"value":"1","valueType":"Integer"}]','代码构建','BUILD',1692539956836,1692539956836,NULL,NULL,NULL,NULL,NULL,NULL,1),
(2,'304d5182969945dda37bf974bc322c83','等待执行','a13bf21127284a348ae151e78bbecc0c',NULL,'[{"description":"节点等待时长","name":"waitTime","value":"300"}]',NULL,'[]','这个节点可以用于两个任务之间不期望立即执行的场景，比如部署与测试功能一般可在服务部署之后等待5min然后再开始功能测试。','WAIT',1692540079424,1692540079424,NULL,NULL,NULL,NULL,NULL,NULL,1),
(3,'24a60706af63443e9721b8653b67fb3a','环境部署','3dcd3dc023234abc8892001426d1d3ec',NULL,'[{"description":"环境Id","name":"envId","type":"select","value":""}]',NULL,'[]','当前节点支持将构建好的代码部署到指定的环境，这里说的环境是在系统的环境管理中添加，流水线部署的环境可在流水线中自定义配置。','DEPLOY',1692540178899,1692540178899,NULL,NULL,NULL,NULL,NULL,NULL,1),
(4,'08fd64be475c49c89daf872a540fe99e','功能测试','ce78243933964da78c09c9122c043053',NULL,'[{"description":"选择任务","name":"taskId","type":"select","value":""}]',NULL,'[{"compareKey":"percent","description":"执行成功率","operator":">=","showCompare":true,"value":"90","valueType":"Integer"}]','当前节点用于服务功能测试，具体的功能用例在Windy系统的“用例管理”功能中实现。测试任务在流水线中配置选择，成功率是指测试任务的成功百分比只有在测试任务达到设置值之后当前节点运行才算成功。','TEST',1692540382487,1692540382487,NULL,NULL,NULL,NULL,NULL,NULL,1),
(5,'89de9bdb09a647d2b43c8c386e12d413','审批','5851a43339974fa6b9100c7509502a21',NULL,'[{"description":"审批最大等待时长(秒)","name":"maxWait","value":"604800"}]',NULL,'[]','这个节点用于线上发布功能，针对线上代码共在相关功能测试完成之后，由审核人员确认是否发布，这个功能是可选项。','APPROVAL',1692540478118,1692540478118,NULL,NULL,NULL,NULL,NULL,NULL,1),
(6,'34dabe9de45543fdafd3031875c4d4ca','合入主干','3884dbd25e974a508554bf575648fa92',NULL,'[{"description":"是否删除分支","name":"deleteBranch","value":"false"}]',NULL,'[]','当前节点用于线上发布，线上发布流水线功能测试和审批都完成就可以将对应的分支合并到master节点中。','MERGE',1692540555777,1692540555777,NULL,NULL,NULL,NULL,NULL,NULL,1),
(7,'5f8e2a1c9d3b4e6f8a1c3e5d7b9f2a4c','制品上传','7b1c9e4d2f8a4c6e9b3d5a7f1e2c4d68',NULL,'[]',NULL,'[]','将构建节点产生的构建产物直接上传为制品，需位于构建节点之后','ARTIFACT',1766112000000,1766112000000,NULL,NULL,NULL,NULL,NULL,NULL,1),
(8,'a1b2c3d4e5f64789a0b1c2d3e4f5b601','PR审核','a1b2c3d4e5f64789a0b1c2d3e4f5a601',NULL,'[]',NULL,'[]','同步Git平台PR的CR审核状态，CR达标后节点自动通过，PR被关闭或合并后节点自动结束','PR_REVIEW',1766400000000,1766400000000,NULL,NULL,NULL,NULL,NULL,NULL,1),
(9,'a1b2c3d4e5f64789a0b1c2d3e4f5b602','合并PR','a1b2c3d4e5f64789a0b1c2d3e4f5a602',NULL,'[]',NULL,'[]','审核通过且前序节点完成后自动在Git平台合并PR，支持合并后创建tag与删除源分支','PR_MERGE',1766400000000,1766400000000,NULL,NULL,NULL,NULL,NULL,NULL,1);
INSERT OR IGNORE INTO `pipeline_node` (`id`, `node_id`, `stage_id`, `pipeline_id`, `node_name`, `type`, `config`, `create_time`, `update_time`, `sort_order`, `parallel`) VALUES
(1926164053739196417,'f618079d09de45b6b38158007a58ec6a','b62e3c5459aa44e899d548b93ba3f853','e9750851db224383b49a0952d8bf1245','代码构建',1,'{"actionId":"62a0f23ab666417e9a7116d4e78a70a4","compareInfo":[{"compareKey":"status","description":"构建状态","operator":"=","showCompare":false,"value":"1","valueType":"Integer"}],"paramList":{"pomPath":"pom.xml"}}',1748068271479,1748068271479,3,0),
(1926191554700111873,'b2171631b61f44aca0c59f46662fb5f4','f1dfecc3dd5444abb72b59773be1b9de','4dd645438ba6496590be022af87e662b','代码构建',1,'{"actionId":"62a0f23ab666417e9a7116d4e78a70a4","compareInfo":[{"compareKey":"status","description":"构建状态","operator":"=","showCompare":false,"value":"1","valueType":"Integer"}],"paramList":{"pomPath":"pom.xml"}}',1748074828216,1748074828216,3,0),
(1926191554763026435,'6f735ca315e04ba88e5ce07592258609','b5bd718a91234ed19bca6dcb3e58bc2f','4dd645438ba6496590be022af87e662b','环境部署',11,'{"actionId":"24a60706af63443e9721b8653b67fb3a","compareInfo":[],"paramList":{"envId":"50ec1db3137d43b49fc7a1f3b447475f"}}',1748074828228,1748074828228,5,0),
(1926191554830135297,'768e9f4a041a4b858cbf7a7515af8e1b','2bb242e5503d4c0699d54b1c5215d466','4dd645438ba6496590be022af87e662b','功能测试',111,'{"actionId":"08fd64be475c49c89daf872a540fe99e","compareInfo":[{"compareKey":"percent","description":"执行成功率","operator":">=","showCompare":true,"value":"90","valueType":"Integer"}],"paramList":{"taskId":"65f8105fa5184f0e9c4185cf0e5e3c1c"}}',1748074828237,1748074828237,7,0);
INSERT OR IGNORE INTO `pipeline_stage` (`id`, `stage_id`, `pipeline_id`, `config_id`, `stage_name`, `type`, `create_time`, `update_time`, `sort_order`) VALUES
(1926164053609172994,'51bc56bedcf844359b087ea95535696a','e9750851db224383b49a0952d8bf1245',NULL,'开始',0,1748068271434,1748068271434,1),
(1926164053609172995,'b62e3c5459aa44e899d548b93ba3f853','e9750851db224383b49a0952d8bf1245','07db7de5f7df4b7fa570ef9b14af24e9','代码构建',1,1748068271448,1748068271448,2),
(1926164053806305281,'6df0715b03084be5a466ff730451b662','e9750851db224383b49a0952d8bf1245',NULL,'结束',11,1748068271486,1748068271486,4),
(1926191554570088450,'086139b2834c47068031ec8ab84ff756','4dd645438ba6496590be022af87e662b',NULL,'开始',0,1748074828183,1748074828183,1),
(1926191554570088451,'f1dfecc3dd5444abb72b59773be1b9de','4dd645438ba6496590be022af87e662b','07db7de5f7df4b7fa570ef9b14af24e9','构建代码',1,1748074828189,1748074828189,2),
(1926191554763026434,'b5bd718a91234ed19bca6dcb3e58bc2f','4dd645438ba6496590be022af87e662b','3dcd3dc023234abc8892001426d1d3ec','部署代码到环境',11,1748074828222,1748074828222,4),
(1926191554763026436,'2bb242e5503d4c0699d54b1c5215d466','4dd645438ba6496590be022af87e662b','ce78243933964da78c09c9122c043053','自动化测试用例执行',111,1748074828232,1748074828232,6),
(1926191554830135298,'a8cb0368a73242f1a2859efb8e3669b6','4dd645438ba6496590be022af87e662b',NULL,'结束',1111,1748074828241,1748074828241,8);
INSERT OR IGNORE INTO `resource` (`id`, `resource_id`, `resource_name`, `parent_id`, `sort_order`, `content`, `visible`, `icon`, `create_time`, `update_time`, `operate`, `resource_type`) VALUES
(2,'5ec9cf42c9be42c8bf5fe80becaa0b82','所有接口',NULL,1,'/**',1,NULL,0,1724926335281,'*',1),
(3,'5ec9cf42c9be42c8bf5fe80becaa0b81','个人工作台-菜单',NULL,1,'m10000',0,NULL,1729251038123,1729490156389,'GET',2),
(4,'11f53ad0e5d74271acc3a54ab49fcf8f','空间-菜单',NULL,1,'m10001',0,NULL,1729479075905,1729479159991,'GET',2),
(5,'d614ef76633f430f87d6a106a18c5456','服务-菜单',NULL,NULL,'m10002',0,NULL,1729479150049,1729479150049,'GET',2),
(6,'661134052c5940bfa7352631d111a2b0','api管理-菜单',NULL,NULL,'m10003',0,NULL,1729479192318,1729479192318,'GET',2),
(7,'b154bfe0d1794d45995b43f64736ebeb','变更列表',NULL,NULL,'m10004',0,NULL,1729479235014,1729479235014,'GET',2),
(8,'a2d2cb4268b9464e927ee5dde0f5f6a1','流水线-菜单',NULL,NULL,'m10005',0,NULL,1729479259634,1729479259634,'GET',2),
(9,'3b3fdf57d0144ba2b35ddbb04b205f52','流水线节点管理-菜单',NULL,NULL,'m10006',0,NULL,1729479360833,1729479360833,'GET',2),
(10,'602a55cc3cad46119ecf1cc2b3711e1d','功能测试-菜单',NULL,NULL,'m10007',0,NULL,1729479393377,1729479393377,'GET',2),
(11,'445c003a63e7470ca207a81395237b90','e2e测试-菜单',NULL,NULL,'m10008',0,NULL,1729479416565,1729479416565,'GET',2),
(12,'ddf1ebba0d8d47adb854316a6fd734da','模版管理-菜单',NULL,NULL,'m10009',0,NULL,1729479443148,1729479443148,'GET',2),
(13,'4e0d5e38ab9c49f9aac800d56faaaa62','任务管理-菜单',NULL,NULL,'m10010',0,NULL,1729479466180,1729479466180,'GET',2),
(14,'afcda114c6a74bd0af2d4689bc3e291c','系统配置-菜单',NULL,NULL,'m10011',0,NULL,1729479493325,1729479493325,'GET',2),
(15,'6005aa08f0654ba7a472ed141f0ac2f4','RBAC管理-菜单',NULL,NULL,'m10012',0,NULL,1729479545890,1729479545890,'GET',2),
(16,'f56084e422ad47bd9ec6db947d0103b8','环境管理-菜单',NULL,NULL,'m10013',0,NULL,1729479579035,1729479579035,'GET',2),
(17,'dd93e97155474881acfdcd85e1e82a1d','监控-菜单',NULL,NULL,'m10014',0,NULL,1729479789969,1729479789969,'GET',2),
(18,'bc61847f6157470aa5f43357319620e4','工作台-菜单',NULL,NULL,'m10015',0,NULL,1729490009789,1729490009789,'GET',2),
(19,'14c97e8e22114ed39311c552a458bb99','服务管理-菜单',NULL,NULL,'m10016',0,NULL,1729490033258,1729490033258,'GET',2),
(20,'2143e3e0ea3b4ca8a1363705e76afbbd','流水线管理-菜单',NULL,NULL,'m10017',0,NULL,1729490066505,1729490066505,'GET',2),
(21,'de6fc3b200e146b298afcff2c3e37da5','测试管理-菜单',NULL,NULL,'m10018',0,NULL,1729490084762,1729490084762,'GET',2),
(22,'2604a737963942f6aef116217f7f2e89','系统管理-菜单',NULL,NULL,'m10019',0,NULL,1729490107995,1729490107995,'GET',2),
(23,'7686bfb566964a2b93b1c076f825cca6','发布审批-按钮',NULL,0,'m10020',0,NULL,1729747055432,1734490153951,'GET',2),
(24,'9b8f6be42458c130ce6ecc6691305a3e','系统审计-菜单',NULL,NULL,'m10021',0,NULL,1766112000000,1766112000000,'GET',2),
(25,'perm:df76e87fe9ac561770cf9d3146cb6034','系统审计-查看',NULL,12,'audit:read',1,NULL,1766112000000,1766112000000,'*',1);
INSERT OR IGNORE INTO `role` (`id`, `role_id`, `role_name`, `description`, `sort`, `status`, `create_time`, `update_time`) VALUES
(1,'5422e309eb7545279a3378ui706112602','API接口权限','默认情况下用户不允许访问所有API接口，所以默认情况下组织角色需要绑定当前API权限，否则用户无法正常使用',NULL,1,1733742273566,1734489201027),
(2,'5422e309eb7545279a33787706112601','工作台菜单角色','查看和管理需求、缺陷、工作项、迭代，所有人员都使用',NULL,1,1729483007049,1734490101062),
(3,'98322792c9f84e199b75d34ab0b4a92e','服务管理菜单角色','维护代码服务配置信息以及服务的API管理，开发人员使用',NULL,1,1729490179280,1734490060549),
(4,'ea7de5d96d2e4e4992b98baef75d4238','流水线菜单角色','用来服务的构建与流水线管理功能，开发人员使用',NULL,1,1729490218534,1734490035123),
(5,'7ba4833884d54607b2af7267ef09984e','测试管理菜单角色','测试相关的菜单功能，开发与测试人员使用',NULL,1,1729490282204,1734489997140),
(6,'fa16a5f788784e25a280fb6adadfc831','系统管理菜单角色','系统配置和环境管理功能',NULL,1,1729490319683,1734489973527),
(7,'6f1b9ec0df86416186b8c0bf2732b8f0','发布审批','用于服务流水线发布审批审核',NULL,1,1729747405966,1729747405966);
INSERT OR IGNORE INTO `role_resource` (`resource_id`, `role_id`) VALUES
('11f53ad0e5d74271acc3a54ab49fcf8f','5422e309eb7545279a33787706112601'),
('14c97e8e22114ed39311c552a458bb99','98322792c9f84e199b75d34ab0b4a92e'),
('2143e3e0ea3b4ca8a1363705e76afbbd','ea7de5d96d2e4e4992b98baef75d4238'),
('2604a737963942f6aef116217f7f2e89','fa16a5f788784e25a280fb6adadfc831'),
('3b3fdf57d0144ba2b35ddbb04b205f52','ea7de5d96d2e4e4992b98baef75d4238'),
('445c003a63e7470ca207a81395237b90','7ba4833884d54607b2af7267ef09984e'),
('4e0d5e38ab9c49f9aac800d56faaaa62','7ba4833884d54607b2af7267ef09984e'),
('5ec9cf42c9be42c8bf5fe80becaa0b81','5422e309eb7545279a33787706112601'),
('5ec9cf42c9be42c8bf5fe80becaa0b82','5422e309eb7545279a3378ui706112602'),
('6005aa08f0654ba7a472ed141f0ac2f4','fa16a5f788784e25a280fb6adadfc831'),
('602a55cc3cad46119ecf1cc2b3711e1d','7ba4833884d54607b2af7267ef09984e'),
('661134052c5940bfa7352631d111a2b0','98322792c9f84e199b75d34ab0b4a92e'),
('7686bfb566964a2b93b1c076f825cca6','6f1b9ec0df86416186b8c0bf2732b8f0'),
('9b8f6be42458c130ce6ecc6691305a3e','fa16a5f788784e25a280fb6adadfc831'),
('a2d2cb4268b9464e927ee5dde0f5f6a1','ea7de5d96d2e4e4992b98baef75d4238'),
('afcda114c6a74bd0af2d4689bc3e291c','fa16a5f788784e25a280fb6adadfc831'),
('b154bfe0d1794d45995b43f64736ebeb','ea7de5d96d2e4e4992b98baef75d4238'),
('bc61847f6157470aa5f43357319620e4','5422e309eb7545279a33787706112601'),
('d614ef76633f430f87d6a106a18c5456','98322792c9f84e199b75d34ab0b4a92e'),
('dd93e97155474881acfdcd85e1e82a1d','fa16a5f788784e25a280fb6adadfc831'),
('ddf1ebba0d8d47adb854316a6fd734da','7ba4833884d54607b2af7267ef09984e'),
('de6fc3b200e146b298afcff2c3e37da5','7ba4833884d54607b2af7267ef09984e'),
('f56084e422ad47bd9ec6db947d0103b8','fa16a5f788784e25a280fb6adadfc831'),
('perm:df76e87fe9ac561770cf9d3146cb6034','fa16a5f788784e25a280fb6adadfc831');
INSERT OR IGNORE INTO `system_config` (`id`, `config_id`, `config_name`, `parent_id`, `type`, `config_detail`, `sort`, `create_time`, `update_time`) VALUES
(1,'b973c0dd53844fc5b241acf79d44e798','default_pipeline',NULL,1,'{"configDetail":"[{\"id\":\"0\",\"name\":\"开始\",\"status\":\"success\",\"root\":true,\"group\":\"0\",\"disable\":true,\"next\":[{\"index\":1,\"weight\":0}]},{\"id\":\"1\",\"name\":\"结束\",\"disable\":true,\"status\":\"success\",\"group\":\"1\",\"root\":true}]"}',1,1692543958895,1692543958895);
INSERT OR IGNORE INTO `user` (`id`, `user_id`, `user_name`, `nick_name`, `password`, `salt`, `password_reset_required`, `status`, `create_time`, `update_time`, `group_id`, `password_update_time`, `last_login_time`, `last_login_ip`, `lock_until`, `password_expire_time`, `mfa_enabled`, `mfa_secret`, `mfa_last_used_step`) VALUES
(1,'d595a3d55b4e47978dd25cb8acb3e753','windy','管理员','$2a$10$Yurw0O0BMrweplFEaKIawOoFfL5VGwYsvJtKxoq.n5wGCO6J8xhme',NULL,1,1,1734488863245,1734488863245,'6af9723bf78445b1a2c2948bc04d97c8',1734488863245,NULL,NULL,NULL,NULL,0,NULL,NULL);
INSERT OR IGNORE INTO `user_role` (`user_id`, `role_id`) VALUES
('6af9723bf78445b1a2c2948bc04d97c8','5422e309eb7545279a33787706112601'),
('6af9723bf78445b1a2c2948bc04d97c8','5422e309eb7545279a3378ui706112602'),
('6af9723bf78445b1a2c2948bc04d97c8','6f1b9ec0df86416186b8c0bf2732b8f0'),
('6af9723bf78445b1a2c2948bc04d97c8','7ba4833884d54607b2af7267ef09984e'),
('6af9723bf78445b1a2c2948bc04d97c8','98322792c9f84e199b75d34ab0b4a92e'),
('6af9723bf78445b1a2c2948bc04d97c8','ea7de5d96d2e4e4992b98baef75d4238'),
('6af9723bf78445b1a2c2948bc04d97c8','fa16a5f788784e25a280fb6adadfc831'),
('8484171e0805487ca4afdb990c2a74d8','6f1b9ec0df86416186b8c0bf2732b8f0');
INSERT OR IGNORE INTO `windy_group` (`id`, `group_id`, `group_name`, `description`, `create_time`, `update_time`, `parent_id`) VALUES
(1,'6af9723bf78445b1a2c2948bc04d97c8','默认组织',NULL,1724926244041,1734488795970,NULL);
