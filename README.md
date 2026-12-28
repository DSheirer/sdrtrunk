![Gradle Build](https://github.com/dsheirer/sdrtrunk/actions/workflows/gradle.yml/badge.svg)
![Nightly Release](https://github.com/dsheirer/sdrtrunk/actions/workflows/nightly.yml/badge.svg)
[![Latest Release](https://img.shields.io/github/v/release/DSheirer/sdrtrunk?label=release)](https://github.com/DSheirer/sdrtrunk/releases/latest)
[![Downloads](https://img.shields.io/github/downloads/DSheirer/sdrtrunk/total)](https://github.com/DSheirer/sdrtrunk/releases)
[![License](https://img.shields.io/github/license/DSheirer/sdrtrunk)](LICENSE)
[![Plumber Score](https://score.getplumber.io/github.com/DSheirer/sdrtrunk.svg)](https://score.getplumber.io/github.com/DSheirer/sdrtrunk)
[![Discord](https://img.shields.io/badge/chat-on%20Discord-5865F2?logo=discord&logoColor=white)](https://discord.gg/HJQaKYE)
[![support-google_groups-blue](https://img.shields.io/badge/support-google_groups-blue)](https://groups.google.com/g/sdrtrunk)

# sdrtrunk
A cross-platform java application for decoding, monitoring, recording and streaming trunked mobile and related radio protocols using Software Defined Radios (SDR).

### Supported Decoders
[![Decoder: APCO25 Phase 1](https://img.shields.io/badge/Decoder-APCO25%20Phase%201-blue)](https://github.com/DSheirer/sdrtrunk/wiki/Playlist-Editor#p25-phase-1)
[![Decoder: APCO25 Phase 2](https://img.shields.io/badge/Decoder-APCO25%20Phase%202-blue)](https://github.com/DSheirer/sdrtrunk/wiki/Playlist-Editor#p25-phase-2)
[![Decoder: APCO25 HVD](https://img.shields.io/badge/Decoder-APCO25%20HVD-green)](https://github.com/DSheirer/sdrtrunk/wiki/Playlist-Editor#p25-hvd)
[![Decoder: OpenSky](https://img.shields.io/badge/Decoder-OpenSky-blue)](https://github.com/DSheirer/sdrtrunk/wiki/Playlist-Editor#opensky)
[![Decoder: DMR](https://img.shields.io/badge/Decoder-DMR-blue)](https://github.com/DSheirer/sdrtrunk/wiki/Playlist-Editor#dmr)
[![Decoder: dPMR](https://img.shields.io/badge/Decoder-dPMR-blue)](https://github.com/DSheirer/sdrtrunk/wiki/Playlist-Editor#dpmr)
[![Decoder: D-STAR](https://img.shields.io/badge/Decoder-D--STAR-blue)](https://github.com/DSheirer/sdrtrunk/wiki/Playlist-Editor#d-star)
[![Decoder: M17](https://img.shields.io/badge/Decoder-M17-blue)](https://github.com/DSheirer/sdrtrunk/wiki/Playlist-Editor#m17)
[![Decoder: NXDN](https://img.shields.io/badge/Decoder-NXDN-blue)](https://github.com/DSheirer/sdrtrunk/wiki/Playlist-Editor#nxdn)
[![Decoder: TETRA](https://img.shields.io/badge/Decoder-TETRA-blue)](https://github.com/DSheirer/sdrtrunk/wiki/Playlist-Editor#tetra)
[![Decoder: TETRAPOL](https://img.shields.io/badge/Decoder-TETRAPOL-blue)](https://github.com/DSheirer/sdrtrunk/wiki/Playlist-Editor#tetrapol)
[![Decoder: Yaesu System Fusion](https://img.shields.io/badge/Decoder-Yaesu%20System%20Fusion%20(YSF)-blue)](https://github.com/DSheirer/sdrtrunk/wiki/Playlist-Editor#yaesu-system-fusion-ysf)
[![Decoder: EDACS](https://img.shields.io/badge/Decoder-EDACS-blue)](https://github.com/DSheirer/sdrtrunk/wiki/Playlist-Editor#edacs-extended-addressing)
[![Decoder: Motorola Type II](https://img.shields.io/badge/Decoder-Motorola%20Type%20II-orange)](https://github.com/DSheirer/sdrtrunk/wiki/Playlist-Editor#motorola-type-ii)
[![Decoder: MPT-1327](https://img.shields.io/badge/Decoder-MPT--1327-orange)](https://github.com/DSheirer/sdrtrunk/wiki/Playlist-Editor#mpt-1327)
[![Decoder: LTR](https://img.shields.io/badge/Decoder-LTR-orange)](https://github.com/DSheirer/sdrtrunk/wiki/Playlist-Editor#ltr-and-ltr-net)
[![Decoder: LTR-Net](https://img.shields.io/badge/Decoder-LTR--Net-orange)](https://github.com/DSheirer/sdrtrunk/wiki/Playlist-Editor#ltr-and-ltr-net)
[![Decoder: Passport](https://img.shields.io/badge/Decoder-Passport-orange)](https://github.com/DSheirer/sdrtrunk/wiki/Playlist-Editor#passport)
[![Decoder: NBFM](https://img.shields.io/badge/Decoder-NBFM-blueviolet)](https://github.com/DSheirer/sdrtrunk/wiki/Playlist-Editor#nbfm)
[![Decoder: AM](https://img.shields.io/badge/Decoder-AM-blueviolet)](https://github.com/DSheirer/sdrtrunk/wiki/Playlist-Editor#am)
[![Decoder: APRS](https://img.shields.io/badge/Decoder-APRS-green)](https://github.com/DSheirer/sdrtrunk/wiki/Playlist-Editor#aprs)
[![Decoder: DGPS](https://img.shields.io/badge/Decoder-DGPS-green)](https://github.com/DSheirer/sdrtrunk/wiki/Playlist-Editor#dgps)

Blue: digital voice. Orange: analog trunking. Violet: analog voice. Green: data. Data decoders (4FSK 9600, CTCSS, DCS,
Fleetsync II, LJ1200, MDC-1200, Morse code ID, POCSAG/FLEX pager and Tait 1200) run alongside NBFM channels. See
[Supported Radio Protocols](https://github.com/DSheirer/sdrtrunk/wiki#supported-radio-protocols).

### Digital Voice Audio
Most digital voice decoders need the [JMBE](https://github.com/DSheirer/jmbe) audio library to produce audio. Create or
update it from the audio codec settings in sdrtrunk. Version 3.3.0 or later supports all of these decoders.

| Decoder | Minimum JMBE version |
|---|---|
| APCO25 Phase 1 and 2, DMR, dPMR, NXDN, OpenSky (AMBE+2), Yaesu System Fusion | 1.0.0 |
| EDACS ProVoice | 3.0.0 |
| TETRA (ACELP and AMR) | 3.1.0 |
| D-STAR | 3.2.0 |
| TETRAPOL (experimental) | 3.3.0 |
| M17 | Not required |

Encrypted calls are not decoded to audio. OpenSky calls that use the older vocoder are muted. TETRAPOL audio uses
estimated codec tables, and its speech quality has not been verified against a real radio. Encrypted TETRAPOL calls are
only identified on traffic channels that are followed from a control channel.

> ## 📖 [Read the sdrtrunk User Manual](https://github.com/DSheirer/sdrtrunk/wiki/User-Manual)
> New to sdrtrunk? Start with the **[Getting Started](https://github.com/DSheirer/sdrtrunk/wiki/Getting-Started)** guide,
> then use the **[User Manual](https://github.com/DSheirer/sdrtrunk/wiki/User-Manual)** and
> **[How-To Guides](https://github.com/DSheirer/sdrtrunk/wiki/How-To-Guides)** to set up tuners, playlists, aliases and streaming.

* [Help/Wiki Home Page](https://github.com/DSheirer/sdrtrunk/wiki)
* [Getting Started](https://github.com/DSheirer/sdrtrunk/wiki/Getting-Started)
* [User Manual](https://github.com/DSheirer/sdrtrunk/wiki/User-Manual)
* [How-To Guides](https://github.com/DSheirer/sdrtrunk/wiki/How-To-Guides)
* [FAQ](https://github.com/DSheirer/sdrtrunk/wiki/FAQ)
* [Download](https://github.com/DSheirer/sdrtrunk/releases)
* [Support](https://github.com/DSheirer/sdrtrunk/wiki/Support)

![sdrtrunk primary application window decoding a P25 trunked radio system](https://github.com/DSheirer/sdrtrunk/wiki/images/application_overview.png)
**Figure 1:** sdrtrunk decoding a P25 Phase 1 simulcast trunked radio system

## Download the Latest Release
All release versions of sdrtrunk are available from the [releases](https://github.com/DSheirer/sdrtrunk/releases) tab.

* **(alpha)** These versions are under development feature previews and likely to contain bugs and unexpected behavior.
* **(beta)** These versions are currently being tested for bugs and functionality prior to final release.
* **(final)** These versions have been tested and are the current release version.

## Download Nightly Software Build
The [nightly](https://github.com/DSheirer/sdrtrunk/releases/tag/nightly) release contains current builds of the software 
for all supported operating systems.  This version of the software may contain bugs and may not run correctly.  However, 
it let's you preview the most recent changes and fixes before the next software release.  **Always backup your 
playlist(s) before you use the nightly builds.**  Note: the nightly release is updated each time code changes are 
committed to the code base, so it's not really 'nightly' as much as it is 'current'.

## Minimum System Requirements
* **Operating System:** Windows (~~32 or~~ 64-bit), Linux (~~32 or~~ 64-bit) or Mac (64-bit, 12.x or higher)
* **CPU:** 4-core
* **RAM:** 8GB or more (preferred).  Depending on usage, 4GB may be sufficient.

## Creating a Release (Maintainers)
Releases are built and published automatically by the [Release](.github/workflows/release.yml) GitHub workflow
whenever a version tag is pushed to the repository.

The version is taken from the tag, so there is no version number to update in the code. Create and push a tag
with a leading `v`, following the naming convention described in `gradle.properties` (e.g. `v0.6.2-alpha-1`,
`v0.6.2-beta-1` or `v0.6.2`):
```
git tag v0.6.2-beta-1
git push origin v0.6.2-beta-1
```

Builds made from an untagged commit get a version like `0.6.2-beta-1-14-g4626d567` (14 commits after the
`v0.6.2-beta-1` tag, at commit `4626d567`), with `-dirty` appended when there are uncommitted changes.

The workflow then:
* Verifies that the version the build derives from git matches the tag and fails if it does not.
* Builds and tests the code, then creates the release zips for Linux, Mac and Windows (x86-64 and aarch64).
* Creates a GitHub release titled `Version <version>` with auto-generated release notes (a "What's Changed" list of
the PRs merged since the previous version tag), and attaches the six zip
files plus a `SHA256SUMS` checksum file.
* Marks tags containing a dash (alpha and beta versions) as pre-releases. Tags without a dash become full releases.

If the workflow fails part way through, fix the problem and re-run it from the Actions tab. It resumes from the
draft release left behind. It won't modify a release that has already been published. To rebuild a published
release, delete the release and the tag on GitHub, then push the tag again.

## Updating Workflow Actions (Maintainers)
`.github/workflows/actions.lock` records the commit of every action the workflows use (GitHub's
[workflow dependency lockfile](https://docs.github.com/en/actions/how-tos/secure-your-work/lock-workflow-dependencies)).
When a workflow gains, drops or changes a `uses:` line, refresh it with the `actions-lock` GitHub CLI extension
and commit it with the workflow change:
```
gh extension install github/gh-actions-lock
gh actions-lock
```
