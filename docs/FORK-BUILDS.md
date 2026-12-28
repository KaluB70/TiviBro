# Test builds from your own fork

Your fork's `dev` branch is TiviBro's newest `main`, the branches you are working on, and the files that make test builds.  Each branch is a single commit there, however many it has itself.  Every push to it is built, and your LG TV, Android box and phone offer it as an update inside TiviBro.  No files to move.

Only `dev` has these files.  **Start your own branches from TiviBro's `main`, never from `dev`**, and they stay clean for a pull request.  Don't commit on `dev` itself: it is made again from scratch every time, from the branches listed in `fork-branches.txt`.

## Everyday use

Once in your clone:

```bash
git config alias.dev '!git fetch -q origin dev && git show origin/dev:scripts/fork-sync.sh | bash -s --'
```

Then, from any branch:

| Command | What it does |
|---|---|
| `git dev` | Brings `dev` up to date with TiviBro's `main` and the newest push of every listed branch, and starts a build |
| `git dev add my-branch` | Puts a branch in (push it to your fork first) |
| `git dev remove my-branch` | Takes it out |

A branch that doesn't merge cleanly is left out and named, and the rest still go in.  So is one that TiviBro has taken in already: remove it when you see that.

After about six minutes, open TiviBro: it offers the new build when it starts.  Already open: **Settings > System > Check for updates** on the TV and box, or the update button in the phone app.  What's new shows the branches in it and the latest commits.

## Set up once

1. **A signing key for the LG TV.**  The TV only installs updates signed with a key it knows, so your builds need a key of your own.  On a computer with the GitHub CLI (in Git Bash on Windows), with your fork's name:

   ```bash
   openssl genrsa 3072 | gh secret set UPDATE_SIGNING_KEY --repo YOU/TiviBro
   ```

   Do this before the first install on the TV: a build made without the key can't update itself.  After adding it, open the newest **Fork test build** run under **Actions** and choose **Re-run all jobs**.  If you ever replace the key, install the next build on the TV by hand once.
2. **Install the first build by hand** from your fork's Releases page:
   - **LG TV, rooted:** `curl -fsSL https://raw.githubusercontent.com/ohmybahgosh/TiviBro/main/scripts/tv/install.sh | TIVIBRO_REPO=YOU/TiviBro sh -s -- --pre`.  It takes the place of the TiviBro on the TV and keeps its settings.
   - **LG TV, Developer Mode:** `ares-install` with the `.ipk`.  TiviBro can't install updates by itself on such a TV, so this is needed for every build.
   - **Android box:** `tivibro-tv-….apk`.
   - **Phone:** `tivibro-phone-….apk`.

On Android it installs as **TiviBro Dev** beside the real app, with its own settings.  Both can run at once: a test build's web editor is on port **18787** (the real app's is 8787) and its phone app connection on 47830 (47810), so in the phone app they are two TVs.  A port you chose yourself under **Settings > Phone app and web editor > Port** stays.

## Keep main up to date by itself

`.github/workflows/fork-main.yml` moves your fork's `main` up to TiviBro's once a day.  It never overwrites anything: if your `main` has a commit of its own, the run fails and `main` stays as it is.  To run it now: **Actions > Fork main sync > Run workflow**.  Set it up once:

1. Make a key that may push to your fork, and store its private half as the secret `MAIN_SYNC_KEY`:

   ```bash
   ssh-keygen -q -t ed25519 -N '' -C main-sync -f main-sync
   gh repo deploy-key add main-sync.pub --allow-write --title "Fork main sync" --repo YOU/TiviBro
   gh secret set MAIN_SYNC_KEY --repo YOU/TiviBro < main-sync
   rm main-sync main-sync.pub
   ```
2. Make `dev` the default branch, since GitHub runs schedules only from there: `gh repo edit YOU/TiviBro --default-branch dev`.

It doesn't touch `dev`: run `git dev` for that.

## Good to know

- Versions are numbered from alpha 5001, above TiviBro's own, and a newer build always wins.
- The newest ten builds stay on the Releases page.  On a rooted LG TV, **Go back to an earlier version** lists them.
- To return to the real TiviBro on an LG TV, install it from the Homebrew Channel or with the installer above without `TIVIBRO_REPO`.
- `.github/workflows/fork-build.yml` does nothing on TiviBro's own repository.  The source keeps pointing at TiviBro's releases; `scripts/fork-stamp.js` changes only the build's copy.
