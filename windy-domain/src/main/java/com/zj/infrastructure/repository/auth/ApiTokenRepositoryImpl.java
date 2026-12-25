package com.zj.infrastructure.repository.auth;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.zj.common.utils.OrikaUtil;
import com.zj.domain.entity.bo.auth.ApiTokenBO;
import com.zj.domain.repository.auth.IApiTokenCommandRepository;
import com.zj.infrastructure.entity.po.auth.ApiToken;
import com.zj.infrastructure.mapper.auth.ApiTokenMapper;
import java.util.List;
import org.springframework.stereotype.Repository;

@Repository
public class ApiTokenRepositoryImpl extends ServiceImpl<ApiTokenMapper, ApiToken> implements
    IApiTokenCommandRepository {

    @Override
    public List<ApiTokenBO> getTokensByUserId(String userId) {
        List<ApiToken> apiTokens = list(Wrappers.lambdaQuery(ApiToken.class)
            .eq(ApiToken::getUserId, userId)
            .orderByDesc(ApiToken::getCreateTime));
        return OrikaUtil.convertList(apiTokens, ApiTokenBO.class);
    }

    @Override
    public List<ApiTokenBO> getAllTokens(String userId) {
        boolean hasUser = userId != null && !userId.trim().isEmpty();
        List<ApiToken> apiTokens = list(Wrappers.lambdaQuery(ApiToken.class)
            .eq(hasUser, ApiToken::getUserId, userId)
            .orderByDesc(ApiToken::getCreateTime));
        return OrikaUtil.convertList(apiTokens, ApiTokenBO.class);
    }

    @Override
    public ApiTokenBO getTokenByTokenId(String tokenId) {
        ApiToken apiToken = getOne(Wrappers.lambdaQuery(ApiToken.class)
            .eq(ApiToken::getTokenId, tokenId));
        return OrikaUtil.convert(apiToken, ApiTokenBO.class);
    }

    @Override
    public ApiTokenBO getTokenByHash(String tokenHash) {
        ApiToken apiToken = getOne(Wrappers.lambdaQuery(ApiToken.class)
            .eq(ApiToken::getTokenHash, tokenHash));
        return OrikaUtil.convert(apiToken, ApiTokenBO.class);
    }

    @Override
    public Boolean createToken(ApiTokenBO apiTokenBO) {
        ApiToken apiToken = OrikaUtil.convert(apiTokenBO, ApiToken.class);
        apiToken.setCreateTime(System.currentTimeMillis());
        return save(apiToken);
    }

    @Override
    public Boolean updateToken(ApiTokenBO apiTokenBO) {
        ApiToken apiToken = OrikaUtil.convert(apiTokenBO, ApiToken.class);
        return update(apiToken, Wrappers.lambdaQuery(ApiToken.class)
            .eq(ApiToken::getTokenId, apiTokenBO.getTokenId()));
    }

    @Override
    public Boolean deleteToken(String tokenId) {
        return remove(Wrappers.lambdaQuery(ApiToken.class).eq(ApiToken::getTokenId, tokenId));
    }

    @Override
    public Boolean updateLastUsedTime(String tokenId, Long lastUsedTime) {
        ApiToken apiToken = new ApiToken();
        apiToken.setLastUsedTime(lastUsedTime);
        return update(apiToken, Wrappers.lambdaQuery(ApiToken.class).eq(ApiToken::getTokenId, tokenId));
    }

    @Override
    public Boolean revokeTokensByUserId(String userId) {
        ApiToken apiToken = new ApiToken();
        apiToken.setStatus(0);
        return update(apiToken, Wrappers.lambdaQuery(ApiToken.class)
            .eq(ApiToken::getUserId, userId)
            .eq(ApiToken::getStatus, 1));
    }
}
