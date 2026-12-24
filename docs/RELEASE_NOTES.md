# Writing release notes

The app shows the GitHub release description, and nothing else, under What's new. It draws headings, lists, links,
code and HTTPS pictures. The Build workflow takes the description from the version's section in `CHANGELOG.md`,
which needs the lines `What's new:` and `Fixed:`. A release can be edited on GitHub afterwards to add detail or pictures.

A fuller description can use these parts; leave out the empty ones.

```markdown
## What's New
## New Features
## Improvements
## Bug Fixes
## Performance
## Compatibility

![What the picture shows](https://...)
```
