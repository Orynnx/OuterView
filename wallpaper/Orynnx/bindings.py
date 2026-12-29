"""Optional native MIUI data sources for a host that supports read-only MAML bindings."""
from xml.etree import ElementTree as ET

WEATHER_URI = 'content://weather/actualWeatherData/2'
STEPS_URI = 'content://com.mi.health.provider.main/activity/steps/brief'


def _gravity(parent):
    # Native TYPE_GRAVITY (m/s2, x right / y up / z out of the screen). This is
    # a local motion sensor, not a network or location capability. The shipped
    # package includes it; portable_bindings() below is only for the MGL probe.
    gravity=ET.SubElement(parent,'SensorBinder',name='gravitySource',type='gravity',
                          rate='1',threshold='0.02',enable='true')
    for index,axis in enumerate('XYZ'):
        ET.SubElement(gravity,'Variable',name='ovGravity'+axis,index=str(index),
                      type='double',default='0')


def portable_bindings():
    """Motion-only bindings for the experimental MGL prototype manifest."""
    parent=ET.Element('VariableBinders')
    _gravity(parent)
    return parent


def binders():
    parent=ET.Element('VariableBinders')
    _gravity(parent)
    charge=ET.SubElement(parent,'BroadcastBinder',name='powerSource',
                         action='android.intent.action.BATTERY_CHANGED')
    ET.SubElement(charge,'Variable',name='ovBatteryStatus',extra='status',type='int',default='0')
    for name,uri,count,interval,variables in [
        ('weatherSource',WEATHER_URI,'ovWeatherRows',900,
         (('ovTemperature','temperature','string'),('ovDescription','description','string'))),
        ('stepsSource',STEPS_URI,'ovStepRows',180,
         (('ovSteps','steps','int'),('ovGoal','goal','int'))),
    ]:
        provider=ET.SubElement(parent,'ContentProviderBinder',name=name,uri=uri,countName=count,
            updateInterval=str(interval),columns=','.join(c for _,c,_ in variables))
        for k,column,kind in variables:
            ET.SubElement(provider,'Variable',name=k,column=column,type=kind,row='0')
    return parent
