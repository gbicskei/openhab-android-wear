// One-shot seed of initial states for the wearOH feature test items (featuretest.items).
// Runs once when the file is loaded; delete the file afterwards.
const { items, log } = require('openhab');
const logger = log('FeatureTestSeed');

const seed = {
  FT_Light1: 'ON', FT_Light2: 'OFF', FT_Lock: 'ON', FT_Siren: 'OFF', FT_ACPower: 'ON', FT_OptSwitch: 'OFF',
  FT_Gate: 'OFF', FT_GateState: 'CLOSED',
  FT_Dimmer1: '40', FT_Dimmer2: '60', FT_Dimmer3: '0', FT_DimmerOpt: '50', FT_DimmerG1: '20', FT_DimmerG2: '80',
  FT_Color1: '120,100,60', FT_Color2: '240,80,0',
  FT_Shutter1: '30', FT_Shutter2: '70',
  FT_Setpoint: '22', FT_ACSetpoint: '24', FT_Temp: '21.5 °C', FT_Outdoor: '-3.4 °C',
  FT_Power: '3200 W', FT_Battery: '0.8 %',
  FT_Scene: 'Evening', FT_Trigger: 'idle',
  FT_Door: 'CLOSED', FT_Window: 'OPEN',
  FT_Sw1: 'ON', FT_Sw2: 'OFF', FT_Sw3: 'ON', FT_Sw4: 'OFF', FT_Sw5: 'ON', FT_Sw6: 'OFF', FT_Sw7: 'ON'
};

for (const [name, state] of Object.entries(seed)) {
  try {
    items.getItem(name).postUpdate(state);
  } catch (e) {
    logger.warn('Seed failed for {}: {}', name, e);
  }
}
logger.info('Seeded {} featuretest items', Object.keys(seed).length);
