package com.zj.auth.provider.oidc;

import lombok.Data;

/**
 * OIDC 发现文档中的必要端点。
 *
 * @author guyuelan
 */
@Data
public class OidcProviderMetadata {

    private String issuer;

    private String authorizationEndpoint;

    private String tokenEndpoint;

    private String jwksUri;

    private long fetchTime;
}
