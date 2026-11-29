package com.macro.mall.sdc.e5;

import com.macro.mall.common.exception.ApiException;
import com.macro.mall.dto.UpdateAdminPasswordParam;
import com.macro.mall.mapper.UmsAdminLoginLogMapper;
import com.macro.mall.mapper.UmsAdminMapper;
import com.macro.mall.security.util.JwtTokenUtil;
import com.macro.mall.service.impl.UmsAdminServiceImpl;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/**
 * E5-00 改后专有严格契约测试：不再使用双口径 try/catch 兼容旧返回码 -1/-2，
 * 若服务退回返回负数状态码会立刻变红，防止静默协议回归。
 */
class SDCE500PasswordContractTest {
    private static final PasswordEncoder ENCODER = new BCryptPasswordEncoder();
    private UmsAdminMapper adminMapper;
    private UmsAdminServiceImpl service;

    @BeforeEach
    void setUp() {
        adminMapper = mock(UmsAdminMapper.class);
        service = new UmsAdminServiceImpl();
        ReflectionTestUtils.setField(service, "adminMapper", adminMapper);
        ReflectionTestUtils.setField(service, "passwordEncoder", ENCODER);
        ReflectionTestUtils.setField(service, "jwtTokenUtil", mock(JwtTokenUtil.class));
        ReflectionTestUtils.setField(service, "loginLogMapper", mock(UmsAdminLoginLogMapper.class));
    }

    @Test
    void blankPasswordUpdateStrictlyThrowsApiExceptionInsteadOfReturningMinusOne() {
        UpdateAdminPasswordParam param = new UpdateAdminPasswordParam();
        param.setUsername("admin");
        ApiException ex = assertThrows(ApiException.class, () -> service.updatePassword(param));
        assertEquals("提交参数不合法", ex.getMessage());
        verify(adminMapper, never()).updateByPrimaryKey(any());
    }

    @Test
    void unknownAdminPasswordUpdateStrictlyThrowsApiExceptionInsteadOfReturningMinusTwo() {
        when(adminMapper.selectByExample(any())).thenReturn(List.of());
        UpdateAdminPasswordParam param = new UpdateAdminPasswordParam();
        param.setUsername("ghost");
        param.setOldPassword("old");
        param.setNewPassword("new");
        ApiException ex = assertThrows(ApiException.class, () -> service.updatePassword(param));
        assertEquals("找不到该用户", ex.getMessage());
        verify(adminMapper, never()).updateByPrimaryKey(any());
    }
}
