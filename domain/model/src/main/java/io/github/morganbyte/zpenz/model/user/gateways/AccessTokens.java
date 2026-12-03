package io.github.morganbyte.zpenz.model.user.gateways;

import io.github.morganbyte.zpenz.model.user.AccessToken;
import io.github.morganbyte.zpenz.model.user.UserId;

/** Puerto que emite los access tokens. */
public interface AccessTokens {

    AccessToken issue(UserId user);
}
