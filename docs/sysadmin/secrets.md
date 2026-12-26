# Passwords and keys of the portal

The portal needs some secrets, such as the password of its database and the keys for soffits.
[The guide for a secure setup](../audit/secure-setup.md#secrets) lists them. This page says where to put
them. The ways are in the order that we advise.

## 1. An environment variable

A setting in `portal.properties`, `uPortal.properties` and the other files can also come from an environment
variable. Write the name in capitals with `_` for each dot and hyphen:

| Setting | Environment variable |
| --- | --- |
| `hibernate.connection.password` | `HIBERNATE_CONNECTION_PASSWORD` |
| `org.apereo.portal.soffit.jwt.signatureKey` | `ORG_APEREO_PORTAL_SOFFIT_JWT_SIGNATUREKEY` |

The portal takes the environment variable, also when a file has the setting. In Kubernetes, take its value from a secret with
`secretKeyRef`. In Amazon ECS, use `secrets` in the container definition. The portal reads it once, at the
start, so restart the portal after a change.

These settings are read in another way and don't look at the environment. Use a file for them:

* the user name and password of a learning record store (`org.apereo.portal.tincan-api.*`)
* the user names, passwords and keys of `BasicAuthInterceptor` and `ZeroLeggedOAuthInterceptor`
* names that start with `cache.region.`

## 2. A file for each secret

Put each secret in a file of its own. The file has the name of the setting, and its content is the value in
UTF-8. Give the directory to the portal in the environment variable `UP_SECRETS_DIR`:

```console
$ ls /run/secrets/uportal
hibernate.connection.password
org.apereo.portal.soffit.jwt.signatureKey
$ export UP_SECRETS_DIR=/run/secrets/uportal
```

This is how Kubernetes mounts a secret as a volume. The names of settings are allowed as keys of a
Kubernetes secret:

```yaml
apiVersion: v1
kind: Secret
metadata:
  name: uportal
stringData:
  hibernate.connection.password: "..."
  org.apereo.portal.soffit.jwt.signatureKey: "..."
```

* The value in such a file replaces the one in a properties file, and an environment variable replaces both.
* One line break at the end of the file isn't part of the value.
* Files whose names start with a dot, and directories, are left out.
* The portal logs the names of the settings that it found, without their values. It doesn't start if it can't
  read the directory.
* It reads the files at the start only.

`UP_SECRETS_DIR` itself has to be an environment variable.
