package com.zj.infrastructure.repository.service;

import com.zj.contract.model.rpc.PageSize;
import com.zj.contract.support.json.ContractJson;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.zj.contract.model.pipeline.ServiceConfig;
import com.zj.common.utils.OrikaUtil;
import com.zj.domain.entity.bo.service.MicroserviceBO;
import com.zj.domain.entity.bo.service.ResourceMemberBO;
import com.zj.domain.entity.enums.MemberType;
import com.zj.infrastructure.entity.po.service.Microservice;
import com.zj.infrastructure.mapper.service.MicroServiceMapper;
import com.zj.domain.repository.demand.IMemberCommandRepository;
import com.zj.domain.repository.service.IMicroServiceCommandRepository;

import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.stream.Collectors;

import lombok.extern.slf4j.Slf4j;
import org.apache.commons.collections4.CollectionUtils;
import org.springframework.stereotype.Repository;
import org.springframework.util.StringUtils;

/**
 * @author guyuelan
 * @since 2023/6/20
 */

@Slf4j
@Repository
public class MicroServiceRepository extends ServiceImpl<MicroServiceMapper, Microservice> implements
    IMicroServiceCommandRepository {

  private final IMemberCommandRepository memberRepository;

  public MicroServiceRepository(IMemberCommandRepository memberRepository) {
    this.memberRepository = memberRepository;
  }


  @Override
  public String createService(String userId, MicroserviceBO microserviceBO) {
    Microservice microservice = convertService(microserviceBO);
    microservice.setCreateTime(System.currentTimeMillis());
    microservice.setUpdateTime(System.currentTimeMillis());
    boolean save = save(microservice);
    if (save) {
      ResourceMemberBO resourceMemberBO = new ResourceMemberBO();
      resourceMemberBO.setResourceId(microservice.getServiceId());
      resourceMemberBO.setRelationId(userId);
      resourceMemberBO.setMemberType(MemberType.SERVICE_MEMBER.getType());
      boolean result = memberRepository.addResourceMember(resourceMemberBO);
      log.info("add service member result = {}", result);
    }
    return save ? microservice.getServiceId() : null;
  }

  @Override
  public boolean updateService(MicroserviceBO microserviceBO) {
    Microservice microservice = convertService(microserviceBO);
    microservice.setUpdateTime(System.currentTimeMillis());
    return update(microservice, Wrappers.lambdaUpdate(Microservice.class)
            .eq(Microservice::getServiceId, microservice.getServiceId()));
  }

  @Override
  public Boolean deleteService(String serviceId) {
    return remove(
        Wrappers.lambdaUpdate(Microservice.class).eq(Microservice::getServiceId, serviceId));
  }

  @Override
  public MicroserviceBO queryServiceDetail(String serviceId) {
    Microservice microservice = getOne(
        Wrappers.lambdaQuery(Microservice.class).eq(Microservice::getServiceId, serviceId));
    return convertServiceBO(microservice);
  }

  @Override
  public List<MicroserviceBO> getServiceByIds(List<String> serviceIdList) {
    List<Microservice> microservices = list(Wrappers.lambdaQuery(Microservice.class).in(Microservice::getServiceId,
            serviceIdList));
    return convertServiceBOList(microservices);
  }

  @Override
  public List<MicroserviceBO> getUserRelatedServices(String currentUserId) {
    List<ResourceMemberBO> resourceMembers = memberRepository.getByRelationMember(currentUserId,
            MemberType.SERVICE_MEMBER.getType());
    if (CollectionUtils.isEmpty(resourceMembers)) {
      return Collections.emptyList();
    }
    List<String> serviceIds = resourceMembers.stream().map(ResourceMemberBO::getResourceId).collect(Collectors.toList());
    return list(Wrappers.lambdaQuery(Microservice.class).in(Microservice::getServiceId, serviceIds)).stream()
        .map(MicroServiceRepository::convertServiceBO)
        .collect(Collectors.toList());
  }

  @Override
  public PageSize<MicroserviceBO> getServices(Integer pageNo, Integer size, String name, List<String> serviceIds) {
    IPage<Microservice> iPage = new Page<>(pageNo, size);
    LambdaQueryWrapper<Microservice> queryWrapper = Wrappers.lambdaQuery(Microservice.class);
    if (!StringUtils.isEmpty(name)) {
      queryWrapper.like(Microservice::getServiceName, name);
    }

    if (CollectionUtils.isNotEmpty(serviceIds)) {
      queryWrapper.in(Microservice::getServiceId, serviceIds);
    }

    IPage<Microservice> pageList = page(iPage, queryWrapper);
    PageSize<MicroserviceBO> page = new PageSize<>();
    page.setTotal(pageList.getTotal());
    page.setData(convertServiceBOList(pageList.getRecords()));
    return page;
  }

  @Override
  public MicroserviceBO getServiceByGitUrl(String gitUrl) {
    Microservice microservice = getOne(Wrappers.lambdaQuery(Microservice.class).eq(Microservice::getGitUrl, gitUrl));
    return convertServiceBO(microservice);
  }

  @Override
  public List<MicroserviceBO> getAllServices() {
    List<Microservice> list = list();
    return convertServiceBOList(list);
  }

  private static Microservice convertService(MicroserviceBO microserviceBO) {
    Microservice microservice = OrikaUtil.convert(microserviceBO, Microservice.class);
    microservice.setConfig(ContractJson.write(microserviceBO.getServiceConfig()));
    return microservice;
  }

  private static MicroserviceBO convertServiceBO(Microservice microservice) {
    if (Objects.isNull(microservice)) {
      return null;
    }
    MicroserviceBO microserviceBO = OrikaUtil.convert(microservice, MicroserviceBO.class);
    microserviceBO.setServiceConfig(ContractJson.read(microservice.getConfig(), ServiceConfig.class));
    return microserviceBO;
  }

  private static List<MicroserviceBO> convertServiceBOList(List<Microservice> serviceList) {
    return serviceList.stream().map(MicroServiceRepository::convertServiceBO).collect(Collectors.toList());
  }
}
