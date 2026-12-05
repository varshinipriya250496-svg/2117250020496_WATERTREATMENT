const video = document.querySelector('#camera');
const canvas = document.querySelector('#capture');
const result = document.querySelector('#result');
const status = document.querySelector('#modelStatus');
const cameraButton = document.querySelector('#cameraButton');
const scanButton = document.querySelector('#scanButton');
const placeholder = document.querySelector('#placeholder');
let model = null;
let stream = null;
let locked = false;

(async function loadModel() {
  try {
    model = await mobilenet.load({ version: 2, alpha: 1.0 });
    status.textContent = 'Ready. Start the camera or choose a photo.';
    scanButton.disabled = false;
  } catch (error) {
    status.textContent = 'Could not load image recognition. Check your internet connection and refresh.';
    console.error(error);
  }
})();

cameraButton.addEventListener('click', async () => {
  if (stream) {
    stream.getTracks().forEach(track => track.stop());
    stream = null;
    video.srcObject = null;
    placeholder.hidden = false;
    cameraButton.textContent = 'Start camera';
    return;
  }
  try {
    stream = await navigator.mediaDevices.getUserMedia({ video: { facingMode: { ideal: 'environment' } }, audio: false });
    video.srcObject = stream;
    placeholder.hidden = true;
    cameraButton.textContent = 'Stop camera';
  } catch (error) {
    status.textContent = 'Camera permission was not granted or no camera is available. You can choose a photo instead.';
  }
});

scanButton.addEventListener('click', async () => {
  if (!model || !stream || locked) return;
  canvas.width = video.videoWidth;
  canvas.height = video.videoHeight;
  canvas.getContext('2d').drawImage(video, 0, 0);
  await classify(canvas);
});

document.querySelector('#photoInput').addEventListener('change', async event => {
  const file = event.target.files?.[0];
  if (!file || !model) return;
  const image = new Image();
  image.onload = async () => { await classify(image); URL.revokeObjectURL(image.src); };
  image.src = URL.createObjectURL(file);
});

async function classify(image) {
  locked = true;
  status.textContent = 'Checking the item…';
  try {
    const predictions = await model.classify(image, 5);
    result.textContent = wasteMessage(predictions);
    status.textContent = `Possible image labels: ${predictions.slice(0, 3).map(p => p.className).join(', ')}`;
  } catch (error) {
    result.textContent = 'Could not identify the item. Try another angle or choose a clearer photo.';
    status.textContent = 'Image scan did not finish.';
    console.error(error);
  } finally { locked = false; }
}

function wasteMessage(predictions) {
  const labels = predictions.map(p => p.className.toLowerCase());
  const has = (...words) => labels.some(label => words.some(word => label.includes(word)));
  if (has('banana', 'lemon', 'orange', 'apple', 'fruit')) return 'Fruit / food waste\nBin: Compost, where available\nTip: Keep food scraps out of paper recycling.';
  if (has('beer bottle', 'wine bottle', 'water bottle') && has('glass')) return 'Glass bottle\nBin: Glass recycling, where accepted\nTip: Empty it and handle carefully.';
  if (has('pop can', 'soda can', 'tin can', 'can opener', 'aluminum', 'aluminium')) return 'Metal can\nBin: Metal recycling, where accepted\nTip: Empty and rinse it.';
  if (has('cardboard', 'carton', 'packaging')) return 'Cardboard / packaging\nBin: Paper and cardboard recycling, where accepted\nTip: Flatten it and keep it dry.';
  if (has('paper', 'newspaper', 'book jacket')) return 'Paper\nBin: Paper recycling, where accepted\nTip: Keep it clean and dry.';
  if (has('plastic bottle', 'water bottle', 'pop bottle', 'pill bottle')) return 'Possible plastic bottle\nBin: Plastic recycling, where accepted\nTip: Empty and rinse it; local rules vary.';
  if (has('bottle')) return 'Bottle detected\nCheck whether it is glass or plastic, then use the matching recycling bin where accepted.';
  return `Detected: ${predictions[0]?.className || 'an item'}\nThis web demo could not confidently match it to a supported waste type. Check local sorting rules.`;
}

document.querySelector('#speakButton').addEventListener('click', () => {
  if (!('speechSynthesis' in window)) { status.textContent = 'Speech output is not supported by this browser.'; return; }
  speechSynthesis.cancel();
  speechSynthesis.speak(new SpeechSynthesisUtterance(result.textContent));
});

document.querySelector('#resetButton').addEventListener('click', () => {
  result.textContent = 'Show one waste item clearly to the camera.';
  status.textContent = model ? 'Ready. Start the camera or choose a photo.' : 'Loading image recognition model…';
});
