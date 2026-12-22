package com.tbs.app.service.impl.genericapi.auth;

import com.tbs.common.error.AssertUtil;
import com.tbs.web.generic.AbstractGenericApiInstance;
import com.tbs.web.generic.IApiInstancePreAuth;
import com.tbs.web.generic.form.HttpInvokeForm;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.stereotype.Component;

/**
 * 账号激活预授权
 *
 * @author abstergo
 */
@Component
public class AccountActivePreAuth implements IApiInstancePreAuth {
    @Override
    public String getPreAuthId() {
        return "AccountActived";
    }

    @Override
    public void preAuth(UserDetails userDetails, HttpInvokeForm request, AbstractGenericApiInstance apiInstance)
        throws AuthenticationException {
        AssertUtil.isTrue(userDetails.isEnabled()&&!userDetails.isAccountNonLocked()).i18n(com.tbs.app.constant.SystemI18nConstant.AUTH_USER_NOT_ACTIVATED)
            .as(e -> new AuthenticationException(e.getMessage()) {
            }).throwIt();
    }
}
