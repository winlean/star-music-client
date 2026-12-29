import { avSession } from '@kit.AVSessionKit';
import { power, screenLock } from '@kit.BasicServicesKit';
import { fileIo } from '@kit.CoreFileKit';

// Invoked from EntryAbility.onBackground only in the disposable candidate.
// Commands go through the OS controller and the application's normal callbacks.
function sleep(ms: number): Promise<void> {
  return new Promise<void>((resolve) => { setTimeout(resolve, ms); });
}

async function waitState(controller: avSession.AVSessionController, title: string,
  expected: avSession.PlaybackState, minPosition: number = 0): Promise<number> {
  const deadline = Date.now() + 45000;
  let observed = '';
  while (Date.now() < deadline) {
    if (power.isActive()) {
      throw new Error('Screen on during background playback');
    }
    const metadata = await controller.getAVMetadata();
    const state = await controller.getAVPlaybackState();
    const position = state.position?.elapsedTime ?? -1;
    observed = `${metadata.title} ${state.state} ${position}`;
    if (metadata.title === title && state.state === expected && position >= minPosition) {
      return position;
    }
    await sleep(300);
  }
  throw new Error(`Expected ${title} ${expected} >=${minPosition}, observed ${observed}`);
}

export async function checkBackground(dir: string, session: avSession.AVSession | undefined): Promise<void> {
  if (!fileIo.accessSync(dir + '/check-background')) {
    return;
  }
  const file = fileIo.openSync(dir + '/avsession.txt', fileIo.OpenMode.CREATE | fileIo.OpenMode.WRITE_ONLY |
    fileIo.OpenMode.TRUNC);
  try {
    fileIo.writeSync(file.fd, 'background\n');
    if (!session) {
      throw new Error('Missing AVSession');
    }
    const controller = await session.getController();
    const deadline = Date.now() + 45000;
    while (power.isActive() && Date.now() < deadline) {
      await sleep(300);
    }
    const playing = avSession.PlaybackState.PLAYBACK_STATE_PLAY;
    const paused = avSession.PlaybackState.PLAYBACK_STATE_PAUSE;
    const first = (await controller.getAVMetadata()).title ?? '';
    if (first !== 'CloudAlpha' && first !== 'CloudBeta') {
      throw new Error('Unexpected AVSession title ' + first);
    }
    const second = first === 'CloudAlpha' ? 'CloudBeta' : 'CloudAlpha';
    const start = await waitState(controller, first, playing);
    const end = await waitState(controller, first, playing, start + 3000);
    const locked = await screenLock.isScreenLocked();
    fileIo.writeSync(file.fd, `screen-off ${first} ${start}->${end} locked=${locked}\n`);
    await controller.sendControlCommand({ command: 'pause' });
    const stopped = await waitState(controller, first, paused);
    await sleep(1300);
    const later = await waitState(controller, first, paused);
    if (Math.abs(later - stopped) > 250) {
      throw new Error('Progress advanced while paused');
    }
    fileIo.writeSync(file.fd, 'paused\n');
    await controller.sendControlCommand({ command: 'play' });
    await waitState(controller, first, playing, later + 1000);
    fileIo.writeSync(file.fd, 'resumed\n');
    await controller.sendControlCommand({ command: 'playNext' });
    await waitState(controller, second, playing, 500);
    fileIo.writeSync(file.fd, 'next ' + second + '\n');
    await controller.sendControlCommand({ command: 'seek', parameter: 60000 });
    await waitState(controller, second, playing, 59000);
    fileIo.writeSync(file.fd, 'seeked\n');
    await waitState(controller, first, playing, 500);
    fileIo.writeSync(file.fd, 'auto-next ' + first + '\npassed\n');
  } catch (error) {
    fileIo.writeSync(file.fd, 'failed ' + String(error) + '\n');
  } finally {
    fileIo.closeSync(file);
  }
}
