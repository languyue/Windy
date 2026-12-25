package com.zj.infrastructure.repository.auth;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.zj.common.utils.OrikaUtil;
import com.zj.domain.entity.bo.auth.UserIdentityBO;
import com.zj.domain.repository.auth.IUserIdentityCommandRepository;
import com.zj.infrastructure.entity.po.auth.UserIdentity;
import com.zj.infrastructure.mapper.auth.UserIdentityMapper;
import java.util.List;
import org.springframework.stereotype.Repository;

@Repository
public class UserIdentityRepositoryImpl extends ServiceImpl<UserIdentityMapper, UserIdentity>
    implements IUserIdentityCommandRepository {

    @Override
    public UserIdentityBO getIdentity(String providerId, String externalId) {
        UserIdentity userIdentity = getOne(Wrappers.lambdaQuery(UserIdentity.class)
            .eq(UserIdentity::getProviderId, providerId)
            .eq(UserIdentity::getExternalId, externalId));
        return OrikaUtil.convert(userIdentity, UserIdentityBO.class);
    }

    @Override
    public List<UserIdentityBO> getIdentitiesByUserId(String userId) {
        List<UserIdentity> identities = list(Wrappers.lambdaQuery(UserIdentity.class)
            .eq(UserIdentity::getUserId, userId));
        return OrikaUtil.convertList(identities, UserIdentityBO.class);
    }

    @Override
    public Boolean createIdentity(UserIdentityBO identityBO) {
        UserIdentity userIdentity = OrikaUtil.convert(identityBO, UserIdentity.class);
        userIdentity.setCreateTime(System.currentTimeMillis());
        userIdentity.setUpdateTime(System.currentTimeMillis());
        return save(userIdentity);
    }

    @Override
    public Boolean deleteIdentity(String providerId, String externalId) {
        return remove(Wrappers.lambdaQuery(UserIdentity.class)
            .eq(UserIdentity::getProviderId, providerId)
            .eq(UserIdentity::getExternalId, externalId));
    }
}
