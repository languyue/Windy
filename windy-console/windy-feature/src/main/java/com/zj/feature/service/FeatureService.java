package com.zj.feature.service;

import com.zj.contract.model.feature.CompareDefine;
import com.zj.common.enums.CompareType;
import com.zj.common.enums.ExecuteType;
import com.zj.common.enums.InvokerType;
import com.zj.contract.support.enums.LogType;
import com.zj.common.enums.TemplateType;
import com.zj.contract.support.exception.ApiException;
import com.zj.contract.support.exception.ErrorCode;
import com.zj.contract.model.dispatch.DispatchTaskModel;
import com.zj.contract.model.dispatch.FeatureDispatchResult;
import com.zj.contract.model.rpc.PageSize;
import com.zj.contract.rpc.IMasterApi;
import com.zj.contract.rpc.IMasterCommand;
import com.zj.common.utils.OrikaUtil;
import com.zj.common.id.UniqueIdService;
import com.zj.domain.entity.bo.feature.ExecutePointBO;
import com.zj.domain.entity.bo.feature.FeatureInfoBO;
import com.zj.domain.entity.bo.feature.TestCaseConfigBO;
import com.zj.domain.entity.bo.feature.TestCaseBO;
import com.zj.domain.repository.feature.IExecutePointCommandRepository;
import com.zj.domain.repository.feature.IFeatureCommandRepository;
import com.zj.feature.entity.BatchDeleteDto;
import com.zj.feature.entity.BatchUpdateFeatures;
import com.zj.feature.entity.CopyCaseFeatureDto;
import com.zj.feature.entity.ExecutePointDto;
import com.zj.feature.entity.FeatureInfoDto;
import com.zj.feature.entity.FeatureNodeDto;
import com.zj.feature.entity.FeatureOrder;
import com.zj.feature.entity.PasteFeatureDto;
import com.zj.feature.entity.TagFilterDto;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.collections4.CollectionUtils;
import org.apache.commons.lang3.StringUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

@Slf4j
@Service
public class FeatureService {

    public static final String COPY_STRING = " copy";

    private final ExecutePointService executePointService;
    private final TestCaseService testCaseService;
    private final TestCaseConfigService testCaseConfigService;
    private final FeatureTagService featureTagService;
    private final UniqueIdService uniqueIdService;
    private final IFeatureCommandRepository featureRepository;
    private final IMasterApi masterInvoker;
    private final IMasterCommand masterCommand;
    private final TransactionTemplate transactionTemplate;

    public FeatureService(ExecutePointService executePointService, TestCaseService testCaseService,
                          TestCaseConfigService testCaseConfigService, FeatureTagService featureTagService,
                          UniqueIdService uniqueIdService, IFeatureCommandRepository featureRepository,
                          IMasterApi masterInvoker, IMasterCommand masterCommand,
                          TransactionTemplate transactionTemplate) {
        this.executePointService = executePointService;
        this.testCaseService = testCaseService;
        this.testCaseConfigService = testCaseConfigService;
        this.featureTagService = featureTagService;
        this.uniqueIdService = uniqueIdService;
        this.featureRepository = featureRepository;
        this.masterInvoker = masterInvoker;
        this.masterCommand = masterCommand;
        this.transactionTemplate = transactionTemplate;
    }

    public List<FeatureNodeDto> getFeatureTreeList(String testCaseId) {
        List<FeatureInfoBO> featureList = featureRepository.queryFeatureList(testCaseId).stream()
                .sorted(Comparator.comparing(FeatureInfoBO::getSortOrder)).collect(Collectors.toList());
        FeatureNodeDto root = new FeatureNodeDto();
        root = convertTree(featureList, root);
        return root.getChildren();
    }

    /**
     * 递归转为tree结构
     */
    public FeatureNodeDto convertTree(List<FeatureInfoBO> featureList, FeatureNodeDto parent) {
        if (CollectionUtils.isEmpty(featureList)) {
            return parent;
        }

        List<FeatureNodeDto> list = featureList.stream().filter(feature -> Objects.equals(feature.getParentId(),
                parent.getFeatureId())).map(FeatureNodeDto::toNode).collect(Collectors.toList());
        parent.setChildren(list);

        featureList.removeIf(feature -> Objects.equals(feature.getParentId(), parent.getFeatureId()));
        list.forEach(node -> convertTree(featureList, node));
        return parent;
    }

    public FeatureInfoDto getFeatureById(String featureId) {
        FeatureInfoBO featureInfo = featureRepository.getFeatureById(featureId);
        if (Objects.isNull(featureInfo)) {
            throw new ApiException(ErrorCode.FEATURE_NOT_FIND);
        }
        FeatureInfoDto featureInfoDTO = OrikaUtil.convert(featureInfo, FeatureInfoDto.class);
        List<String> featureTags = featureTagService.getFeatureTags(featureId);
        featureInfoDTO.setTags(featureTags);
        return featureInfoDTO;
    }

    public PageSize<FeatureInfoBO> queryFeaturePage(String testCaseId, int page, int size) {
        return featureRepository.queryFeaturePage(testCaseId, page, size);
    }

    public List<FeatureInfoBO> queryFeatureList(String testCaseId) {
        return featureRepository.queryFeatureList(testCaseId);
    }

    @Transactional
    public String createFeature(FeatureInfoDto featureInfoDto) {
        FeatureInfoBO featureInfo = OrikaUtil.convert(featureInfoDto, FeatureInfoBO.class);
        featureInfo.setFeatureId(uniqueIdService.getUniqueId());
        boolean result = featureRepository.createFeature(featureInfo);

        if (CollectionUtils.isNotEmpty(featureInfoDto.getTags())) {
            boolean batchAddTag = featureTagService.batchAddTag(featureInfo.getFeatureId(), featureInfoDto.getTags());
            log.info("batch save tag result={}", batchAddTag);
        }

        log.info("create feature detail result = {}", result);
        return featureInfo.getFeatureId();
    }

    @Transactional
    public String updateFeatureInfo(FeatureInfoDto featureInfoDto) {
        if (Objects.isNull(getFeatureById(featureInfoDto.getFeatureId()))) {
            throw new ApiException(ErrorCode.FEATURE_NOT_FIND);
        }

        FeatureInfoBO featureInfo = OrikaUtil.convert(featureInfoDto, FeatureInfoBO.class);
        boolean result = featureRepository.updateFeatureInfo(featureInfo);
        log.info("update test case feature result={}", result);

        List<ExecutePointDto> executePoints = featureInfoDto.getTestFeatures();
        if (CollectionUtils.isNotEmpty(executePoints)) {
            int featureResult = updateExecutePoint(executePoints);
            if (featureResult < 1) {
                log.info("update feature points result count less than 1");
                throw new ApiException(ErrorCode.BATCH_UPDATE_FEATURE_POINTS_ERROR);
            }
        }

        if (Objects.nonNull(featureInfoDto.getTags())) {
            boolean batchUpdateTag = featureTagService.batchUpdateTag(featureInfo.getFeatureId(), featureInfoDto.getTags());
            log.info("batch update tag result={}", batchUpdateTag);
        }
        return featureInfo.getFeatureId();
    }

    private int updateExecutePoint(List<ExecutePointDto> executePointDtoList) {
        int result = 0;
        if (CollectionUtils.isEmpty(executePointDtoList)) {
            return result;
        }

        return executePointDtoList.stream().mapToInt(executePointVo -> {
            if (Objects.isNull(executePointVo.getPointId())) {
                executePointVo.setPointId(uniqueIdService.getUniqueId());
                String pointId = executePointService.createExecutePoint(executePointVo);
                return StringUtils.isEmpty(pointId) ? 0 : 1;
            }

            String pointId = executePointService.updateExecutePoint(executePointVo);
            return StringUtils.isEmpty(pointId) ? 0 : 1;
        }).sum();
    }

    @Transactional
    public Boolean copyCaseFeatures(CopyCaseFeatureDto copyCaseFeature) {
        TestCaseBO testCase = testCaseService.getTestCase(copyCaseFeature.getTestCaseId());
        testCase.setTestCaseName(testCase.getTestCaseName() + COPY_STRING);
        String newCaseId = testCaseService.createTestCase(testCase);
        log.info("new caseId={} old case Id={}", newCaseId, copyCaseFeature.getTestCaseId());
        if (StringUtils.isBlank(newCaseId)) {
            log.info("create new case failed old case Id={}", copyCaseFeature.getTestCaseId());
            throw new ApiException(ErrorCode.COPY_CASE_FAILED);
        }

        List<FeatureInfoBO> featureList = featureRepository.queryFeatureList(copyCaseFeature.getFeatureIds());
        log.info("get feature list size={}", featureList.size());

        //1 先复制用例
        Long currentTime = System.currentTimeMillis();
        Map<String, String> idRecordMap = new HashMap<>();
        List<FeatureInfoBO> newList = featureList.stream().peek(feature -> {
            String uniqueId = uniqueIdService.getUniqueId();
            idRecordMap.put(feature.getFeatureId(), uniqueId);
            feature.setFeatureId(uniqueId);
            feature.setId(null);
            feature.setTestCaseId(newCaseId);
            feature.setCreateTime(currentTime);
            feature.setUpdateTime(currentTime);
        }).collect(Collectors.toList());
        newList.forEach(feature -> {
            //将之前的父节点换成新的父节点Id
            String oldParentId = feature.getParentId();
            String newParentId = idRecordMap.get(oldParentId);
            feature.setParentId(newParentId);
        });
        boolean savedFeatureBatch = featureRepository.saveBatch(newList);
        log.info("batch save batch features ={} idMap={}", savedFeatureBatch, idRecordMap);

        //2 复制执行点
        List<String> featureIds = new ArrayList<>(idRecordMap.keySet());
        List<ExecutePointBO> executePointList = executePointService.getExecutePointByFeatureIds(featureIds);
        Map<String, List<ExecutePointBO>> pointGroupMap =
                executePointList.stream().collect(Collectors.groupingBy(ExecutePointBO::getFeatureId,
                        Collectors.toList()));
        log.info("get groupBy points featureSize={}", pointGroupMap.size());

        //将获取到的执行点根据featureId映射关系重新设置一次
        List<ExecutePointBO> newExecutePoints = pointGroupMap.keySet().stream().map(oldId -> {
            String newFeatureId = idRecordMap.get(oldId);
            pointGroupMap.get(oldId).forEach(executePoint -> {
                executePoint.setId(null);
                executePoint.setPointId(uniqueIdService.getUniqueId());
                executePoint.setFeatureId(newFeatureId);
                executePoint.setCreateTime(currentTime);
                executePoint.setUpdateTime(currentTime);
            });
            return pointGroupMap.get(oldId);
        }).flatMap(Collection::stream).collect(Collectors.toList());
        boolean saveBatchPoint = executePointService.saveBatch(newExecutePoints);
        log.info("batch save points result={}", saveBatchPoint);

        //3 复制全局变量
        List<TestCaseConfigBO> caseConfigs = testCaseConfigService.getTestCaseConfigs(copyCaseFeature.getTestCaseId());
        caseConfigs.forEach(config -> {
            config.setUnionId(newCaseId);
            config.setId(null);
        });
        Integer addConfigCount = testCaseConfigService.addCaseConfigs(caseConfigs);
        log.info("copy global count={} configSize={}", addConfigCount, caseConfigs.size());
        return addConfigCount > 0;
    }

    public boolean deleteByFeatureId(String featureId) {
        List<FeatureInfoBO> subFeatures = featureRepository.getSubFeatures(featureId);
        if (!CollectionUtils.isEmpty(subFeatures)) {
            throw new ApiException(ErrorCode.SUB_FEATURE_EXIST);
        }
        // 执行历史与执行明细的写权在 master，必须先于本地事务下发：
        // SQLite WAL 下本地事务先读后写、期间 master 提交了其它写，会因读快照过期报 database is locked
        deleteFeatureHistories(Collections.singletonList(featureId));
        Boolean result = transactionTemplate.execute(status -> {
            executePointService.deleteByFeatureId(featureId);
            featureTagService.deleteByFeatureId(featureId);
            return featureRepository.deleteByFeatureId(featureId);
        });
        log.info("delete feature featureId={} result={}", featureId, result);
        return Boolean.TRUE.equals(result);
    }

    public Boolean batchDeleteByFeatureId(BatchDeleteDto batchDeleteDto) {
        List<String> featureIds = batchDeleteDto.getFeatures();
        if (CollectionUtils.isEmpty(featureIds)) {
            return false;
        }
        deleteFeatureHistories(featureIds);
        Boolean result = transactionTemplate.execute(status -> {
            executePointService.deleteByFeatureIds(featureIds);
            featureTagService.deleteByFeatureIds(featureIds);
            return featureRepository.batchDeleteByFeatureId(featureIds);
        });
        log.info("batch delete feature size={} result={}", featureIds.size(), result);
        return Boolean.TRUE.equals(result);
    }

    private void deleteFeatureHistories(List<String> featureIds) {
        boolean historyDeleted = masterCommand.deleteFeatureHistoriesByFeatureIds(featureIds);
        if (!historyDeleted) {
            log.info("delete feature histories failed featureIds={}", featureIds);
            throw new ApiException(ErrorCode.DELETE_FEATURE_FAILED);
        }
    }

    public List<FeatureNodeDto> filterFeaturesByTag(TagFilterDto tagFilterDTO) {
        List<FeatureInfoBO> featuresByTag = getFeaturesByTag(tagFilterDTO);
        FeatureNodeDto featureNode = new FeatureNodeDto();
        featureNode = convertTree(featuresByTag, featureNode);
        return featureNode.getChildren();
    }

    public List<FeatureInfoBO> getFeaturesByTag(TagFilterDto filterDto) {
        List<FeatureInfoBO> featureList = featureRepository.queryFeatureList(filterDto.getTestCaseId());
        if (CollectionUtils.isEmpty(featureList)) {
            return Collections.emptyList();
        }

        List<String> featuresTags = featureTagService.getFeaturesByTag(filterDto.getTags());
        if (CollectionUtils.isEmpty(featuresTags)) {
            return Collections.emptyList();
        }

        // 过滤出符合标签的 feature
        List<FeatureInfoBO> matchedFeatures = featureList.stream()
                .filter(feature -> featuresTags.contains(feature.getFeatureId()))
                .collect(Collectors.toList());

        // 找到所有相关的父节点
        Set<FeatureInfoBO> resultSet = new HashSet<>(matchedFeatures);
        for (FeatureInfoBO feature : matchedFeatures) {
            findParents(featureList, feature.getParentId(), resultSet);
        }
        return new ArrayList<>(resultSet);
    }

    /**
     * 递归查找父节点
     */
    private void findParents(List<FeatureInfoBO> allFeatures, String parentId, Set<FeatureInfoBO> resultSet) {
        if (Objects.isNull(parentId)) {
            return;
        }
        for (FeatureInfoBO feature : allFeatures) {
            if (parentId.equals(feature.getFeatureId()) && !resultSet.contains(feature)) {
                resultSet.add(feature); // 添加父节点到结果集合
                findParents(allFeatures, feature.getParentId(), resultSet); // 递归查找父节点
            }
        }
    }

    public Boolean executeFeature(String featureId) {
        FeatureInfoDto feature = getFeatureById(featureId);
        if (Objects.isNull(feature)) {
            log.info("can not find feature={}", featureId);
            throw new ApiException(ErrorCode.FEATURE_NOT_FIND);
        }

        DispatchTaskModel dispatchTaskModel = new DispatchTaskModel();
        dispatchTaskModel.setType(LogType.FEATURE.getType());
        dispatchTaskModel.setSourceIds(Collections.singletonList(featureId));
        dispatchTaskModel.setSourceName(feature.getFeatureName());
        FeatureDispatchResult dispatchResult = masterInvoker.runFeatureTask(dispatchTaskModel);
        if (!dispatchResult.accepted()) {
            log.info("run feature failed featureId={} message={}", featureId, dispatchResult.getMessage());
            throw new ApiException(ErrorCode.FEATURE_RUN_FAILED);
        }
        return true;
    }

    public Boolean pasteFeatures(PasteFeatureDto copyFeature) {
        FeatureInfoBO targetFeature = featureRepository.getFeatureById(copyFeature.getTargetFeature());
        if (Objects.isNull(targetFeature)) {
            log.info("can not find target feature={}", copyFeature.getTargetFeature());
            throw new ApiException(ErrorCode.FEATURE_NOT_FIND);
        }

        List<ExecutePointBO> executePoints =
                executePointService.getExecutePointByFeatureIds(copyFeature.getFeatureIds());
        Map<String, List<ExecutePointBO>> featurePointsMap =
                executePoints.stream().collect(Collectors.groupingBy(ExecutePointBO::getFeatureId));

        List<FeatureInfoBO> featureInfos = featureRepository.queryFeatureList(copyFeature.getFeatureIds());
        featureInfos.forEach(feature -> {
            //将用例关联的执行点也复制懂啊新的用例下
            String newFeatureId = uniqueIdService.getUniqueId();
            List<ExecutePointBO> existPoints = featurePointsMap.get(feature.getFeatureId());
            existPoints = existPoints.stream().map(point -> {
                point.setId(null);
                point.setPointId(uniqueIdService.getUniqueId());
                point.setFeatureId(newFeatureId);
                point.setUpdateTime(System.currentTimeMillis());
                point.setCreateTime(System.currentTimeMillis());
                return point;
            }).collect(Collectors.toList());
            boolean saveBatch = executePointService.saveBatch(existPoints);
            log.info("batch save execute point result ={}", saveBatch);

            feature.setId(null);
            feature.setFeatureName(feature.getFeatureName() + "  Copy");
            feature.setFeatureId(newFeatureId);
            feature.setUpdateTime(System.currentTimeMillis());
            feature.setCreateTime(System.currentTimeMillis());
            feature.setParentId(copyFeature.getTargetFeature());
            feature.setTestCaseId(targetFeature.getTestCaseId());
        });
        return featureRepository.saveBatch(featureInfos);
    }

    @Transactional
    public Boolean batchUpdateFeatures(BatchUpdateFeatures batchUpdateFeatures) {
        List<String> featureIds =
                batchUpdateFeatures.getFeatureOrders().stream().map(FeatureOrder::getFeatureId).collect(Collectors.toList());
        Map<String, Long> featureMap =
                featureRepository.queryFeatureList(featureIds).stream().collect(Collectors.toMap(FeatureInfoBO::getFeatureId, FeatureInfoBO::getId));
        List<FeatureInfoBO> features =
                batchUpdateFeatures.getFeatureOrders().stream().map(featureOrder -> {
                    FeatureInfoBO feature = OrikaUtil.convert(featureOrder, FeatureInfoBO.class);
                    feature.setId(featureMap.get(feature.getFeatureId()));
                    return feature;
                }).collect(Collectors.toList());
        return featureRepository.batchUpdate(features);
    }
}
