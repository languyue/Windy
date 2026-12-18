package com.zj.auth.rest;

import com.zj.auth.entity.UpdatePassword;
import com.zj.auth.service.UserService;
import com.zj.common.digest.DigestEvent;
import com.zj.common.digest.Module;
import com.zj.common.permission.PermissionPoint;
import com.zj.common.permission.RequiresPermission;
import com.zj.contract.interaction.auth.LoginRequest;
import com.zj.contract.interaction.auth.LoginResult;
import com.zj.contract.interaction.auth.ResetPasswordResult;
import com.zj.contract.interaction.auth.UserView;
import com.zj.contract.support.exception.ErrorCode;
import com.zj.contract.model.rpc.PageSize;
import com.zj.contract.model.rpc.ResponseMeta;
import com.zj.domain.entity.bo.auth.UserBO;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/v1/devops")
public class UserRest {

    private final UserService userService;

    public UserRest(UserService userService) {
        this.userService = userService;
    }

    @PostMapping("/user/login")
    @DigestEvent(module = Module.AUTH, event = "auth.login")
    public ResponseMeta<LoginResult> login(@RequestBody LoginRequest loginRequest) {
        return new ResponseMeta<>(ErrorCode.SUCCESS, userService.login(loginRequest));
    }

    @PostMapping("/users")
    @RequiresPermission(PermissionPoint.AUTH_WRITE)
    public ResponseMeta<Boolean> createUser(@RequestBody UserBO userBO) {
        return new ResponseMeta<>(ErrorCode.SUCCESS, userService.createUser(userBO));
    }

    @PutMapping("/users/{userId}")
    @RequiresPermission(PermissionPoint.AUTH_WRITE)
    public ResponseMeta<Boolean> updateUser(@PathVariable("userId") String userId, @RequestBody UserBO userBO) {
        return new ResponseMeta<>(ErrorCode.SUCCESS, userService.updateUser(userId, userBO));
    }

    @PutMapping("/users/{userId}/reset")
    @RequiresPermission(PermissionPoint.AUTH_WRITE)
    public ResponseMeta<ResetPasswordResult> resetPassword(@PathVariable("userId") String userId) {
        return new ResponseMeta<>(ErrorCode.SUCCESS, userService.resetPassword(userId));
    }

    @PutMapping("/users/{userId}/password")
    public ResponseMeta<Boolean> updatePassword(@PathVariable("userId") String userId,
                                               @RequestBody UpdatePassword updatePassword) {
        return new ResponseMeta<>(ErrorCode.SUCCESS, userService.updatePassword(userId, updatePassword));
    }

    @DeleteMapping("/users/{userId}")
    @RequiresPermission(PermissionPoint.AUTH_WRITE)
    public ResponseMeta<Boolean> deleteUser(@PathVariable("userId") String userId) {
        return new ResponseMeta<>(ErrorCode.SUCCESS, userService.deleteUser(userId));
    }

    @GetMapping("/user")
    public ResponseMeta<List<UserView>> getUserByName(@RequestParam("name") String name) {
        return new ResponseMeta<>(ErrorCode.SUCCESS, userService.getUserViewsByName(name));
    }

    @GetMapping("/users/{userId}")
    @RequiresPermission(PermissionPoint.AUTH_READ)
    public ResponseMeta<UserView> getUser(@PathVariable("userId") String userId) {
        return new ResponseMeta<>(ErrorCode.SUCCESS, userService.getUserView(userId));
    }

    @GetMapping("/groups/{groupId}/users")
    @RequiresPermission(PermissionPoint.AUTH_READ)
    public ResponseMeta<PageSize<UserView>> getGroupUsers(@PathVariable("groupId") String groupId,
                                                          @RequestParam(value = "page", defaultValue = "1") Integer page,
                                                          @RequestParam(value = "size", defaultValue = "10") Integer size) {
        return new ResponseMeta<>(ErrorCode.SUCCESS,
            userService.getGroupUserViews(groupId, page, size));
    }

    @GetMapping("/user/detail")
    public ResponseMeta<UserView> login() {
        return new ResponseMeta<>(ErrorCode.SUCCESS, userService.getUserView());
    }
}
