package com.zj.client.handler.feature.executor;

import com.zj.contract.model.feature.exec.FeatureExecuteParam;

public interface IFeatureExecutor {

    void execute(FeatureExecuteParam featureParam);
}
