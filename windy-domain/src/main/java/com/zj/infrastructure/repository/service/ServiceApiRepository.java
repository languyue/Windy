package com.zj.infrastructure.repository.service;

import com.zj.contract.support.json.ContractJson;
import com.fasterxml.jackson.core.type.TypeReference;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.zj.contract.model.service.ApiParamModel;
import com.zj.common.utils.OrikaUtil;
import com.zj.domain.entity.bo.service.ServiceApiBO;
import com.zj.infrastructure.entity.po.service.ServiceApi;
import com.zj.infrastructure.mapper.service.IServiceApiMapper;
import com.zj.domain.repository.service.IServiceApiCommandRepository;
import org.apache.commons.collections4.CollectionUtils;
import org.springframework.stereotype.Repository;

import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.stream.Collectors;

/**
 * @author guyuelan
 * @since 2023/8/8
 */
@Repository
public class ServiceApiRepository extends ServiceImpl<IServiceApiMapper, ServiceApi> implements
        IServiceApiCommandRepository {

    @Override
    public boolean saveApi(ServiceApiBO serviceApi) {
        ServiceApi api = convertServiceApi(serviceApi);
        api.setCreateTime(System.currentTimeMillis());
        api.setUpdateTime(System.currentTimeMillis());
        return save(api);
    }

    @Override
    public boolean saveBatch(List<ServiceApiBO> serviceApis) {
        if (CollectionUtils.isEmpty(serviceApis)) {
            return false;
        }
        long dateNow = System.currentTimeMillis();
        List<ServiceApi> serviceApiList = serviceApis.stream().map(serviceApi -> {
            ServiceApi api = convertServiceApi(serviceApi);
            api.setCreateTime(dateNow);
            api.setUpdateTime(dateNow);
            return api;
        }).collect(Collectors.toList());
        return saveBatch(serviceApiList);
    }

    @Override
    public boolean updateApi(ServiceApiBO serviceApiBO) {
        ServiceApi api = convertServiceApi(serviceApiBO);
        api.setUpdateTime(System.currentTimeMillis());
        return update(api, Wrappers.lambdaUpdate(ServiceApi.class).eq(ServiceApi::getApiId, serviceApiBO.getApiId()));
    }

    @Override
    public boolean deleteApi(String apiId) {
        return remove(Wrappers.lambdaUpdate(ServiceApi.class).eq(ServiceApi::getApiId, apiId));
    }

    @Override
    public boolean batchDeleteApi(List<String> apiIds) {
        if (CollectionUtils.isEmpty(apiIds)) {
            return false;
        }
        return remove(Wrappers.lambdaUpdate(ServiceApi.class).in(ServiceApi::getApiId, apiIds));
    }

    @Override
    public ServiceApiBO getServiceApi(String apiId) {
        ServiceApi api = getOne(Wrappers.lambdaUpdate(ServiceApi.class).eq(ServiceApi::getApiId, apiId));
        if (Objects.isNull(api)) {
            return null;
        }
        return convertServiceApiBO(api);
    }

    @Override
    public List<ServiceApiBO> getApiByService(String serviceId) {
        List<ServiceApi> serviceApis = list(Wrappers.lambdaQuery(ServiceApi.class).eq(ServiceApi::getServiceId, serviceId));
        if (CollectionUtils.isEmpty(serviceApis)) {
            return Collections.emptyList();
        }
        return serviceApis.stream().map(ServiceApiRepository::convertServiceApiBO).collect(Collectors.toList());
    }

    @Override
    public List<ServiceApiBO> getServiceApiList(List<String> apiIds) {
        List<ServiceApi> serviceApis = list(Wrappers.lambdaQuery(ServiceApi.class).in(ServiceApi::getApiId, apiIds));
        return serviceApis.stream().map(ServiceApiRepository::convertServiceApiBO).collect(Collectors.toList());
    }

    private static ServiceApiBO convertServiceApiBO(ServiceApi serviceApi) {
        ServiceApiBO serviceApiBO = OrikaUtil.convert(serviceApi, ServiceApiBO.class);
        serviceApiBO.setRequestParams(ContractJson.readList(serviceApi.getRequestParameter(), ApiParamModel.class));
        serviceApiBO.setResponseParams(ContractJson.readList(serviceApi.getResponseParameter(), ApiParamModel.class));
        Optional.ofNullable(serviceApi.getHeader()).ifPresent(header ->
                serviceApiBO.setHeader(ContractJson.read(header, new TypeReference<Map<String, String>>() {
        })));

        return serviceApiBO;
    }

    private static ServiceApi convertServiceApi(ServiceApiBO serviceApiBO) {
        ServiceApi serviceApi = OrikaUtil.convert(serviceApiBO, ServiceApi.class);
        serviceApi.setRequestParameter(ContractJson.write(serviceApiBO.getRequestParams()));
        serviceApi.setResponseParameter(ContractJson.write(serviceApiBO.getResponseParams()));
        serviceApi.setHeader(ContractJson.write(serviceApiBO.getHeader()));
        return serviceApi;
    }
}
