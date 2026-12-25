package com.zj.master.service;

import com.zj.contract.support.enums.ProcessStatus;
import com.zj.contract.support.json.WireJson;
import com.zj.contract.model.rpc.NodeRecordStatus;
import com.zj.contract.model.rpc.PluginCatalog;
import com.zj.contract.model.rpc.PluginInfo;
import com.zj.contract.model.rpc.PluginSummary;
import com.zj.domain.entity.bo.feature.PluginInfoBO;
import com.zj.domain.entity.bo.pipeline.NodeRecordBO;
import com.zj.domain.repository.feature.IPluginQueryRepository;
import com.zj.domain.repository.pipeline.INodeRecordQueryRepository;
import org.junit.jupiter.api.Test;

import java.util.Collections;
import java.util.List;
import java.util.Objects;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * master 跨进程出口的报文口径：repository 照旧返回 BO，由 service 投影成 contract 视图，
 * 报文里只出现 contract 声明的字段，BO 的 id/状态/上下文等字段不得跟着出进程。
 *
 * @author guyuelan
 */
public class MasterWireViewMappingTest {

  @Test
  void nodeRecordShouldBeProjectedToContractView() {
    NodeRecordBO record = new NodeRecordBO();
    record.setId(1L);
    record.setNodeId("node-1");
    record.setRecordId("record-1");
    record.setHistoryId("history-1");
    record.setCode(1);
    record.setStatus(ProcessStatus.RUNNING.getType());
    record.setResult(Collections.singletonList("running"));
    record.setPipelineContext(Collections.singletonMap("key", "value"));

    RecordQueryService service = new RecordQueryService(
        new FixedNodeRecordRepository(record), null, null);
    NodeRecordStatus status = service.getRecord("record-1");

    assertEquals("record-1", status.getRecordId());
    assertEquals(ProcessStatus.RUNNING.getType(), status.getStatus());
    assertEquals(Collections.singletonList("running"), status.getResult());

    String wire = WireJson.write(status);
    assertFalse(wire.contains("nodeId"), "领域字段不得进入报文: " + wire);
    assertFalse(wire.contains("historyId"), "领域字段不得进入报文: " + wire);
    assertFalse(wire.contains("pipelineContext"), "领域字段不得进入报文: " + wire);
  }

  @Test
  void missingNodeRecordShouldStayNull() {
    RecordQueryService service = new RecordQueryService(
        new FixedNodeRecordRepository(null), null, null);
    assertNull(service.getRecord("record-none"));
  }

  @Test
  void pluginSummaryShouldDropContentAndDomainOnlyFields() {
    PluginsService service = new PluginsService(
        new FixedPluginRepository(Collections.singletonList(buildPluginBO())));
    PluginCatalog catalog = service.getPluginCatalog();
    List<PluginSummary> plugins = catalog.getPlugins();

    assertTrue(catalog.isCleanAll(), "读到完整目录时 client 才能清理本地插件");
    assertEquals(1, plugins.size());
    assertEquals("http", plugins.get(0).getPluginName());
    assertEquals("hash-1", plugins.get(0).getHashValue());

    String wire = WireJson.write(plugins);
    assertFalse(wire.contains("pluginId"), "领域字段不得进入报文: " + wire);
    assertFalse(wire.contains("pluginType"), "领域字段不得进入报文: " + wire);
    assertFalse(wire.contains("createTime"), "领域字段不得进入报文: " + wire);
    assertFalse(wire.contains("fileData"), "列表不得携带插件内容: " + wire);
  }

  @Test
  void emptyCatalogShouldStillBeCleanable() {
    PluginsService service = new PluginsService(new FixedPluginRepository(Collections.emptyList()));

    PluginCatalog catalog = service.getPluginCatalog();

    assertTrue(catalog.isCleanAll(), "空列表同样是完整快照，client 需要据此清空本地插件");
    assertTrue(catalog.getPlugins().isEmpty());
  }

  @Test
  void pluginContentShouldCarryFileDataOnlyOnDemand() {
    PluginsService service = new PluginsService(
        new FixedPluginRepository(Collections.singletonList(buildPluginBO())));

    PluginInfo content = service.getPluginContent("http");

    assertEquals("http", content.getPluginName());
    assertEquals("hash-1", content.getHashValue());
    assertArrayEquals(new byte[] {1, 2}, content.getFileData());
    assertNull(service.getPluginContent("not-exist"), "插件不存在时返回null");
  }

  private static PluginInfoBO buildPluginBO() {
    PluginInfoBO pluginBO = new PluginInfoBO();
    pluginBO.setId(1L);
    pluginBO.setPluginId("plugin-1");
    pluginBO.setPluginName("http");
    pluginBO.setStatus(1);
    pluginBO.setPluginType(1);
    pluginBO.setFileData(new byte[] {1, 2});
    pluginBO.setHashValue("hash-1");
    pluginBO.setCreateTime(1L);
    pluginBO.setUpdateTime(2L);
    return pluginBO;
  }

  private static class FixedPluginRepository implements IPluginQueryRepository {

    private final List<PluginInfoBO> plugins;

    private FixedPluginRepository(List<PluginInfoBO> plugins) {
      this.plugins = plugins;
    }

    @Override
    public List<PluginInfoBO> getAllPlugins() {
      return plugins;
    }

    @Override
    public PluginInfoBO getPluginByName(String pluginName) {
      return plugins.stream()
          .filter(plugin -> Objects.equals(plugin.getPluginName(), pluginName))
          .findFirst().orElse(null);
    }
  }

  /**
   * 只覆盖节点记录的投影，其余查询在 getRecord 链路里用不到
   */
  private static class FixedNodeRecordRepository implements INodeRecordQueryRepository {

    private final NodeRecordBO record;

    private FixedNodeRecordRepository(NodeRecordBO record) {
      this.record = record;
    }

    @Override
    public List<NodeRecordBO> getRecordsByHistoryId(String pipelineHistoryId) {
      return Collections.emptyList();
    }

    @Override
    public List<NodeRecordBO> listRecordsByHistoryIds(List<String> pipelineHistoryIds) {
      return Collections.emptyList();
    }

    @Override
    public NodeRecordBO getRecordById(String nodeRecordId) {
      return record;
    }

    @Override
    public NodeRecordBO getRecordsByNodeIdAndHistory(String pipelineHistoryId, String nodeId) {
      return null;
    }

    @Override
    public List<NodeRecordBO> listNodeRecordsBetween(long startTime, long endTime) {
      return Collections.emptyList();
    }
  }
}
