package com.zj.infrastructure.repository.pipeline;

import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.zj.contract.support.json.ContractJson;
import com.zj.contract.model.rpc.PageSize;
import com.zj.domain.entity.bo.pipeline.PipelineStageBO;
import com.zj.domain.entity.bo.pipeline.PipelineTemplateBO;
import com.zj.domain.repository.pipeline.IPipelineTemplateCommandRepository;
import com.zj.infrastructure.entity.po.pipeline.PipelineTemplate;
import com.zj.infrastructure.mapper.pipeline.PipelineTemplateMapper;
import org.apache.commons.collections4.CollectionUtils;
import org.apache.commons.lang.StringUtils;
import org.springframework.stereotype.Repository;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.stream.Collectors;

/**
 * 流水线模版仓储。
 *
 * <p>stageList 以 JSON 存在单列里，与流水线详情的 stageList 对象同构；复制到服务时由
 * service 层重新生成 stageId / nodeId。</p>
 *
 * @author guyuelan
 */
@Repository
public class PipelineTemplateRepository extends ServiceImpl<PipelineTemplateMapper, PipelineTemplate>
    implements IPipelineTemplateCommandRepository {

  @Override
  public PipelineTemplateBO getTemplate(String templateId) {
    PipelineTemplate template = getOne(Wrappers.lambdaQuery(PipelineTemplate.class)
        .eq(PipelineTemplate::getTemplateId, templateId));
    return convertTemplate(template);
  }

  @Override
  public PageSize<PipelineTemplateBO> listTemplates(String name, String stage, int page, int size) {
    List<String> stages = splitStages(stage);
    IPage<PipelineTemplate> pageObj = new Page<>(page, size);
    IPage<PipelineTemplate> templatePage = page(pageObj, Wrappers.lambdaQuery(PipelineTemplate.class)
        .like(StringUtils.isNotBlank(name), PipelineTemplate::getTemplateName, name)
        .in(CollectionUtils.isNotEmpty(stages), PipelineTemplate::getStage, stages)
        .orderByDesc(PipelineTemplate::getUpdateTime));

    PageSize<PipelineTemplateBO> pageSize = new PageSize<>();
    pageSize.setTotal(templatePage.getTotal());
    pageSize.setData(templatePage.getRecords().stream().map(template -> {
      PipelineTemplateBO templateBO = convertTemplateWithoutStageList(template);
      List<PipelineStageBO> stageList = readStageList(template.getStageList());
      templateBO.setStageCount(stageList.size());
      return templateBO;
    }).collect(Collectors.toList()));
    return pageSize;
  }

  @Override
  public boolean createTemplate(PipelineTemplateBO template) {
    PipelineTemplate pipelineTemplate = convertPipelineTemplate(template);
    long currentTime = System.currentTimeMillis();
    pipelineTemplate.setCreateTime(currentTime);
    pipelineTemplate.setUpdateTime(currentTime);
    pipelineTemplate.setCopyCount(0);
    return save(pipelineTemplate);
  }

  @Override
  public boolean updateTemplate(PipelineTemplateBO template) {
    PipelineTemplate pipelineTemplate = convertPipelineTemplate(template);
    pipelineTemplate.setUpdateTime(System.currentTimeMillis());
    return update(pipelineTemplate, Wrappers.lambdaUpdate(PipelineTemplate.class)
        .eq(PipelineTemplate::getTemplateId, template.getTemplateId()));
  }

  @Override
  public boolean deleteTemplate(String templateId) {
    return remove(Wrappers.lambdaQuery(PipelineTemplate.class)
        .eq(PipelineTemplate::getTemplateId, templateId));
  }

  @Override
  public boolean increaseCopyCount(String templateId) {
    return update(Wrappers.lambdaUpdate(PipelineTemplate.class)
        .eq(PipelineTemplate::getTemplateId, templateId)
        .setSql("copy_count = copy_count + 1"));
  }

  private PipelineTemplate convertPipelineTemplate(PipelineTemplateBO template) {
    PipelineTemplate pipelineTemplate = new PipelineTemplate();
    pipelineTemplate.setTemplateId(template.getTemplateId());
    pipelineTemplate.setTemplateName(template.getTemplateName());
    pipelineTemplate.setStage(normalizeStage(template.getStage()));
    pipelineTemplate.setDescription(template.getDescription());
    pipelineTemplate.setCreateUser(template.getCreateUser());
    pipelineTemplate.setCreateUserName(template.getCreateUserName());
    if (Objects.nonNull(template.getStageList())) {
      pipelineTemplate.setStageList(ContractJson.write(template.getStageList()));
    }
    return pipelineTemplate;
  }

  private PipelineTemplateBO convertTemplate(PipelineTemplate template) {
    if (Objects.isNull(template)) {
      return null;
    }
    PipelineTemplateBO templateBO = convertTemplateWithoutStageList(template);
    List<PipelineStageBO> stageList = readStageList(template.getStageList());
    templateBO.setStageList(stageList);
    templateBO.setStageCount(stageList.size());
    return templateBO;
  }

  private PipelineTemplateBO convertTemplateWithoutStageList(PipelineTemplate template) {
    PipelineTemplateBO templateBO = new PipelineTemplateBO();
    templateBO.setTemplateId(template.getTemplateId());
    templateBO.setTemplateName(template.getTemplateName());
    templateBO.setStage(normalizeStage(template.getStage()));
    templateBO.setDescription(template.getDescription());
    templateBO.setCopyCount(template.getCopyCount());
    templateBO.setCreateUser(template.getCreateUser());
    templateBO.setCreateUserName(template.getCreateUserName());
    templateBO.setCreateTime(template.getCreateTime());
    templateBO.setUpdateTime(template.getUpdateTime());
    return templateBO;
  }

  /**
   * 模版查询支持逗号分隔的多个阶段；查询开发阶段时兼容历史 common 数据
   */
  private List<String> splitStages(String stage) {
    if (StringUtils.isBlank(stage)) {
      return Collections.emptyList();
    }
    List<String> stages = new ArrayList<>(Arrays.stream(stage.split(","))
        .map(String::trim).filter(StringUtils::isNotBlank).distinct()
        .collect(Collectors.toList()));
    if (stages.contains("dev") && !stages.contains("common")) {
      stages.add("common");
    }
    return stages;
  }

  /**
   * 历史数据中的 common 阶段统一按 dev 处理
   */
  private static String normalizeStage(String stage) {
    return "common".equals(stage) ? "dev" : stage;
  }

  private List<PipelineStageBO> readStageList(String stageList) {
    if (StringUtils.isBlank(stageList)) {
      return Collections.emptyList();
    }
    List<PipelineStageBO> stages = ContractJson.readList(stageList, PipelineStageBO.class);
    return CollectionUtils.isEmpty(stages) ? Collections.emptyList() : stages;
  }
}
