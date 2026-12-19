# Security policy

## Supported versions

Security fixes are released for the latest version.

## Report a vulnerability

Send a description to <hello@batuhan.me>. Please do not open a public issue. Include the affected version, the
steps to reproduce the problem and its impact. Do not include real credentials or customer data.

You will receive an answer by email. The fix is published together with a security advisory on GitHub that
credits you, unless you prefer to stay anonymous.

## Scope

These problems are of particular interest:

- Bind values, literals or connection strings that appear in a report, a log or an exception of QuerySlope
- Access to the dashboard from another machine or from another web page
- A report file that executes code when it is opened
- Dashboard functions that are active without `queryslope.enabled`

Reports contain table, column and class names. This is intended and documented in
[Limitations](docs/limitations.md#sql-text).
