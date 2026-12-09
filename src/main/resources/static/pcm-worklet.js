// AudioWorklet: converts mic audio (usually 44.1/48 kHz float) to 16 kHz 16-bit mono PCM
// and posts ~100 ms chunks to the main thread, the format Gemini Live expects.
class PcmEncoder extends AudioWorkletProcessor {
  constructor() {
    super();
    this.ratio = sampleRate / 16000;
    this.chunk = new Int16Array(1600); // 100 ms @ 16 kHz
    this.filled = 0;
    this.pos = 0; // fractional read position into the input stream
  }

  process(inputs) {
    const input = inputs[0] && inputs[0][0];
    if (!input) return true;
    // Simple averaging decimator: good enough for speech, no extra deps.
    while (this.pos < input.length) {
      const start = Math.floor(this.pos);
      const end = Math.min(Math.floor(this.pos + this.ratio), input.length);
      let sum = 0;
      for (let i = start; i < end; i++) sum += input[i];
      const s = Math.max(-1, Math.min(1, sum / Math.max(end - start, 1)));
      this.chunk[this.filled++] = s < 0 ? s * 0x8000 : s * 0x7fff;
      if (this.filled === this.chunk.length) {
        this.port.postMessage(this.chunk.buffer.slice(0));
        this.filled = 0;
      }
      this.pos += this.ratio;
    }
    this.pos -= input.length;
    return true;
  }
}

registerProcessor('pcm-encoder', PcmEncoder);
