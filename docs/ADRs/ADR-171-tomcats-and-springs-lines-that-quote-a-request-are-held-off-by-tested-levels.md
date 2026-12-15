# ADR-171: Tomcat's and Spring's lines that quote a request are held off by levels of their own, each one tested

- **Status:** Accepted
- **Date:** 2026-12-02

## Context

[NFR-19] keeps personal data, and any value a client sent, out of every log line. [ADR-170]
decision 7 holds Spring MVC's quoting loggers off by levels of their own, and says Spring MVC's
other loggers write such values only at DEBUG. A post-merge audit of #301 read the jars the core
runs on and found two lines a client can produce at the default levels, which ADR-170 left out:

- **Tomcat 11.0.27's cookie parser** (`org.apache.tomcat.util.http.parser.Cookie`) writes
  `A cookie header was received [<name>=<value>] that contained an invalid cookie` at INFO.
  - It writes through a `UserDataHelper`, which writes at INFO once a day per JVM and at DEBUG
    after that.
  - Tomcat parses the cookies of every request that carries any, to find a session ID, before any
    filter runs, so the line carries no trace ID.
  - One cookie is enough to trigger it. In its value, a space, a comma, a double quote, a backslash
    or 0x7F will do; in its name, any byte that is no token character, such as a Hebrew letter in
    the name of a cookie that another page of the same site set.
- **Below INFO, Tomcat writes what a request carries.** `Rfc6265CookieProcessor` writes every whole
  `Cookie` header at TRACE, and `Parameters` the query string at TRACE and a malformed parameter's
  value at DEBUG. A raised root level switches them on, and so does Boot's `trace=true`, which
  raises `org.apache.tomcat`, `org.apache.catalina` and `org.springframework` to TRACE without
  touching the root. Once #199 issues it, the refresh cookie in that header is a credential.
- **Spring Framework 7.0.10's handler of static files,** which Boot maps to `/**`, refuses a path
  and writes it whole at WARN (`org.springframework.web.servlet.resource.ResourceHandlerUtils`).
  - It refuses a path that names `META-INF` or `WEB-INF`, holds a URL, or climbs with `../`.
  - Its `PathResourceResolver` writes a path it can't place at WARN too.
  - `org.springframework.web` is held at INFO, so WARN passes.
  - Any client can write one such line per request, such as `GET /x/META-INF/<anything>`, which
    answers 404.

The audit also found that `org.apache.coyote.http11.Http11Processor`, already held at WARN, had no
test that reads its level. Its INFO line for a request Tomcat can't parse quotes the raw target, a
malformed header line or an invalid `Host` value.

Spring Boot 4.1.2 applies `debug=true` and `trace=true` before the explicit `logging.level.*`
entries (`LoggingApplicationListener.initializeFinalLoggingLevels`), so an explicit level wins
over both.

## Decision

Decided on 2 December 2026.

1. **Tomcat's loggers are held at INFO, and its cookie parser at WARN.**
   - `org.apache.tomcat`, `org.apache.catalina` and `org.apache.coyote` are held at INFO, as
     [ADR-170] holds `org.springframework.web`. Neither a raised root level nor Boot's `trace=true`
     can then switch on what Tomcat writes below INFO, the whole cookie header included.
   - The cookie parser writes its line at INFO, so it is held at WARN, beside `Http11Processor`. It
     writes nothing above INFO, so its line stays off whatever the level around it.
2. **Spring's `web.servlet.resource` package is held at ERROR.** It writes nothing above WARN.
   - Boot's mapping of static files stays. An unknown path under `/api` reaches that handler, so the
     access interceptor runs on it and answers the 401 [ADR-148] requires (`WebIT`).
   - Without the mapping, no handler would be found and Spring would answer 404 before any
     interceptor ran.
3. **Each held line is tested twice.**
   - `DispatchFlowApplicationIT` reads the level of every logger held off for NFR-19, so
     `Http11Processor` gets its row now.
   - A test over a real Tomcat shows that no line quotes the request. `WebOverTomcatIT` sends a
     malformed cookie and a path that names `META-INF`, and, as before, a request target Tomcat
     can't parse. The level test can't see a Tomcat version that moves a line to another logger;
     this one can.
   - Tomcat throttles its cookie line once a day per JVM and its request-target line once a day per
     connection processor, writing at DEBUG in between. So an earlier request could make such a test
     pass without proving anything. Failsafe therefore runs the integration tests with
     `org.apache.juli.logging.UserDataHelper.CONFIG=INFO_ALL`, so Tomcat writes each line every
     time, and each test fails whenever its line is written.
4. **ADR-170 is corrected here,** since an accepted ADR's text stays as it was:
   - Its decision 2 extends [ADR-140] decision 5, as ADR-140's status line and the index already
     say. Its text says it enforces it.
   - Its decision 7 says Spring MVC's other loggers write such values only at DEBUG. The handler
     of static files writes them at WARN, which this ADR holds off.
   - Its risk that the levels can be raised names Boot's `debug=true`, which can't raise an
     explicit level, since Boot applies it first. An environment variable for the same logger
     still can.
   - Its first *Revisit when* says "a fourth call site needs the stand-in". It means a class other
     than `ContractErrorHandler` and `ErrorEndpoint` that needs it.

## Consequences

- **Easy:**
  - Neither line reaches the log, at any root level.
  - Each level held for NFR-19 is read by a test, so dropping one fails the build.
- **Hard:**
  - A path the handler of static files refuses leaves only the contract's 404 line at INFO, with
    its status and code.
  - A malformed cookie leaves nothing at all. Debugging either one starts from the trace ID, or
    from raising that one logger on purpose.
  - The level on Spring's resource package also silences its startup warnings about its own
    configuration, such as a resource location that would serve the whole classpath. The core
    configures no resource location of its own.
- **Cost:** five properties, six test rows, two tests over a real Tomcat, and one system
  property for the integration tests.
- **Risk:**
  - **Other library lines.** A Tomcat or Spring line not yet read may write a request value at
    INFO or WARN. The audit read every WARN and ERROR line of Spring's resource package, but it
    only sampled Tomcat's, Hibernate's and Modulith's DEBUG and TRACE output.
  - **Unpinned loggers.** A line below INFO that no level holds stays off only while neither the
    root level nor Boot's `trace=true` raises it, such as the bind values that
    `org.springframework.jdbc.core.StatementCreatorUtils` writes at TRACE.
  - **A response header.** `Http11Processor` writes a response header it drops, value included, at
    WARN, which its level lets through. Every header the core sets today is a constant or holds an ID
    the server made, so no value can reach it; a header that carries a personal value, such as a
    file name, would.
  - **Boot's mapping of static files serves any file that lands in its locations,** with no
    sign-in, outside `/api`: a dependency that ships `META-INF/resources`, such as a webjar, or a
    `static` or `public` folder beside the jar. None does today.

## Alternatives considered

- **Turning off Boot's mapping of static files** (`spring.web.resources.add-mappings=false`).
  Rejected: an unknown path under `/api` would then answer 404 before the access interceptor ran,
  not the 401 of [ADR-148].
- **Tomcat's `org.apache.juli.logging.UserDataHelper.CONFIG=NONE` system property in the core,**
  which silences every `UserDataHelper` line, the cookie's and the request target's alike. The tests
  set the same property to `INFO_ALL` for decision 3, so a line shows rather than hides. Rejected
  for the core:
  - It is a JVM property, set wherever the core starts: the image, `just core-run` and the tests.
    It sits outside Boot's configuration, where it is easy to lose.
  - A level is the means the other held loggers use ([ADR-126]'s SQL loggers, [ADR-170] decision 7).
- **Dropping these lines in Logback,** with a turbo filter on their logger or text. Rejected:
  - It matches text, so a reworded line would get past it.
  - A level does the same job without new code.

## Revisit when

- Tomcat or Spring Framework changes version, a patch release included, as any Spring Boot bump
  brings. The lines that quote a request at INFO or above are then read again.
- The core serves static files, so the resource handler's lines become worth having.
- Another library writes a request value at INFO or above, or the logs move to a tool that
  redacts.

[ADR-126]: ADR-126-jpa-replaces-jooq-and-the-domain-carries-its-mapping.md
[ADR-140]: ADR-140-the-app-wide-web-package-sits-above-the-modules.md
[ADR-148]: ADR-148-the-stand-in-serves-only-its-own-origin-every-unsigned-api-call-answers-401-and-the-guard-outlives-the-session.md
[ADR-170]: ADR-170-spring-mvcs-exceptions-are-logged-by-type-and-stack-trace-never-by-message.md
[NFR-19]: ../requirements/requirements.md#nfr-19
