package com.zj.domain.repository.demand;

import com.zj.domain.entity.bo.auth.UserBO;
import com.zj.domain.entity.bo.service.ResourceMemberBO;
import com.zj.domain.entity.enums.MemberType;
import java.util.List;
import com.zj.domain.repository.marker.ConfigCommandRepository;


/**
 * @author guyuelan
 */
public interface IMemberCommandRepository extends IMemberQueryRepository, ConfigCommandRepository {

  /**
  * 添加资源成员
  * @param resourceMemberBO 资源成员信息
  * @return 是否成功
  */
  boolean addResourceMember(ResourceMemberBO resourceMemberBO);

  /**
  * 删除资源成员
  * @param resourceId 资源ID
  * @param relationId 用户ID
  * @return 是否成功
  */
  boolean deleteResourceMember(String resourceId, String relationId);

  /**
  * 删除指定类型的资源成员
  * @param resourceId 资源ID
  * @param relationId 用户ID
  * @param memberType 成员类型
  * @return 是否成功
  */
  boolean deleteResourceMember(String resourceId, String relationId, MemberType memberType);

  /**
  * 删除资源成员
  * @param resourceId 资源ID
  * @param memberType 成员类型
  * @return 是否成功
  */
  boolean deleteResourceMemberByType(String resourceId, MemberType memberType);

  /**
  * 批量更新成员
  * @param resourceMembers 资源成员列表
  * @param type 类型
  * @return 是否成功
  */
  Boolean batchUpdateMembers(List<ResourceMemberBO> resourceMembers, String type);

}
