# uPortal Session

The purpose of this submodule is to allow Spring Session to be optionally used 
in order to provide support for web session clustering, replication, and 
failover.

Spring Session provides the capability to store web sessions external to the 
Servlet container (Tomcat).  While Spring Session supports several storage 
options, uPortal Session currently only supports using Redis.

Valkey works too, with the same settings.  The end-to-end tests of uPortal-start
ran against one server each of Redis 7.0.15, Redis 8.12.2 and Valkey 9.2.2.

## Enabling

The use of Spring Session is optional.  By default, it is disabled.  In order 
to enable it, use the following environment variable or system property with 
the value of 'redis':

- environment variable:  ORG_APEREO_PORTAL_SESSION_STORETYPE
- system property:  org.apereo.portal.session.storetype

Note that an application property was not used because at the time of servlet 
context initialization, the application properties are not available for use.

## Redis Connection Config

### Mode

There are three modes supported for connecting to Redis:
- cluster
- sentinel
- standalone

The 'org.apereo.portal.session.redis.mode' property should be set to one of these values.
If the property is not found, then the value of 'standalone' will be used by 
default.

#### Cluster

When using cluster mode, the following properties should be used:

- org.apereo.portal.session.redis.cluster.nodes
- org.apereo.portal.session.redis.cluster.maxredirects

#### Sentinel

When using sentinel mode, the following properties should be used:

- org.apereo.portal.session.redis.sentinel.master
- org.apereo.portal.session.redis.sentinel.nodes

#### Standalone

When using standalone mode, the following default values will be used:

- host: 127.0.0.1
- port: 6379

These can be overwritten by using the following properties:

- org.apereo.portal.session.redis.host
- org.apereo.portal.session.redis.port

#### Additional Config

The following properties can optionally be used to additionally configure the 
Redis connection:

- org.apereo.portal.session.redis.timeout
- org.apereo.portal.session.redis.password
- org.apereo.portal.session.redis.database

## Sessions that never time out

A user with a MAX_INACTIVE permission of -1 has a session that never times out.
Redis keeps such a session until the user signs out, or for a year after its
last request, also when the portal restarts.  Allow for these sessions when you
choose the memory of the Redis server.

## Limits

With sessions in Redis, some things differ from sessions in Tomcat:

- The session cookie of the portal is `SESSION`, not `JSESSIONID`.
- Only a session attribute that is set gets stored.  Code that changes an
  object in the session has to call `setAttribute` again.  Tomcat's session
  replication needs this, too.
- Each attribute has to be serializable.  One that isn't loses all changes
  that a request made to the session.
- Only the portal's own session is in Redis.  A portlet from another web
  application has its session in the memory of that Tomcat, under the same id.
  It is gone after a restart and on another node.  Use sticky sessions when you
  have more than one node.
- A web application of a portlet can have servlets of its own.  When the
  browser calls such a servlet, it doesn't see the portlet's session.
  Uploading an attachment in Simple Content fails for this reason.
- When one browser sends another layout change within about 50 ms, only one of
  them is kept, although both are answered as saved.  In Tomcat they wait for
  each other.
