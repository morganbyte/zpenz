package io.github.morganbyte.zpenz.usecase.user;

import io.github.morganbyte.zpenz.model.user.AccessToken;
import io.github.morganbyte.zpenz.model.user.RefreshToken;

/** Los dos tokens de una sesión. */
public record Tokens(AccessToken access, RefreshToken refresh) {
}
