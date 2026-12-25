package com.zj.contract.model.feature;

import com.zj.contract.support.exception.ErrorCode;
import lombok.Data;

@Data
public class CompareResult {
    private boolean compareSuccess;
    private String errorMessage;
    private String description;

    public void setErrorType(ErrorCode errorType){
        this.compareSuccess = false;
        this.errorMessage = errorType.getMessage();
    }
}
