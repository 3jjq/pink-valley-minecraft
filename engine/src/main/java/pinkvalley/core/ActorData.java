package pinkvalley.core;

import pinkvalley.script.State;
import pinkvalley.script.ZClass;

/** The fields GZDoom's Actor class declares as native. Scripts find them by name. */
public abstract class ActorData extends Thinker {
	public Actor snext, target, master, tracer, damageSource, lastHeard, lastEnemy, lastLookActor, alternative, goal, blockingMobj, poisoner, inv;
	public PlayerInfo player;
	public Object viewPos, decalGenerator;
	public Vec3 pos = Vec3.ZERO, prev = Vec3.ZERO, worldOffset = Vec3.ZERO, vel = Vec3.ZERO, spawnPoint = Vec3.ZERO;
	public int thruBits, sprite, frame, fillcolor, floorterrain, tics, damage, projectilekickback, special1, special2, weaponspecial, health, movedir, visdir, movecount;
	public int strafecount, reactionTime, threshold, defThreshold, spawnAngle, startHealth, weaveIndexXY, weaveIndexZ, skillrespawncount, mass, special, tid, tidToHate;
	public int waterLevel, score, accuracy, stamina, painThreshold, floatBobPhase, ripperLevel, ripLevelMin, ripLevelMax, minMissileChance, lastLookPlayerNumber, spawnFlags;
	public int bouncecount, fastChaseStrafeCount, lastpush, activationtype, lastbump, designatedTeam, poisonDamage, poisonDuration, poisonPeriod, poisonDamageReceived;
	public int poisonDurationReceived, poisonPeriodReceived, smokecounter, friendPlayer, translation, painChance, fountaincolor, woundHealth, bloodColor, bloodTranslation;
	public int renderHidden, renderRequired, friendlySeeBlocks, lightlevel, spawnTime, inventoryID, freezetics, renderStyle;
	public Vec2 spriteOffset = Vec2.ZERO, scale = Vec2.ZERO, automapOffsets = Vec2.ZERO;
	public double spriteAngle, spriteRotation, visibleStartAngle, visibleStartPitch, visibleEndAngle, visibleEndPitch, angle, pitch, roll, speed, floatSpeed, alpha, ceilingZ;
	public double floorZ, dropoffZ, height, radius, renderRadius, projectilepassheight, specialf1, specialf2, waterDepth, meleeRange, gravity, floorClip, floatBobStrength;
	public double floatBobFactor, missileChanceMult, meleethreshold, maxtargetrange, bouncefactor, wallbouncefactor, friction, pushfactor, maxDropoffHeight, maxStepHeight;
	public double maxSlopeSteepness, damageFactor, damageMultiply, cameraHeight, cameraFOV, viewAngle, viewPitch, viewRoll, radiusDamageFactor, selfDamageFactor, shadowAimFactor;
	public double shadowPenaltyFactor, stealthAlpha, landingSpeed;
	public String picnum = "-", floorpic = "-", ceilingpic = "-";
	public Sector curSector, floorsector, ceilingsector, blocking3DFloor, blockingCeiling, blockingFloor;
	public State curState, spawnState, seeState, meleeState, missileState;
	public int[] args = new int[5];
	public String damageType = "none", damageTypeReceived = "none", species = "none", poisonDamageType = "none", poisonDamageTypeReceived = "none", painType = "none", deathType = "none";
	public Line blockingLine, movementBlockingLine;
	public String attackSound = "", deathSound = "", seeSound = "", painSound = "", activeSound = "", useSound = "", bounceSound = "", wallBounceSound = "", crushPainSound = "";
	public ZClass telefogSourceType, telefogDestType;

	// Flags, named as in the scripts.
	public boolean bINCHASE, bUNMORPHED, bFLY, bONMOBJ, bARGSDEFINED, bNOSIGHTCHECK, bCRASHED, bWARNBOT, bHUNTPLAYERS, bNOHATEPLAYERS, bSCROLLMOVE, bVFRICTION, bBOSSSPAWNED;
	public boolean bAVOIDINGDROPOFF, bCHASEGOAL, bINCONVERSATION, bARMED, bFALLING, bLINEDONE, bSHATTERING, bKILLED, bBOSSCUBE, bINTRYMOVE, bHANDLENODELAY, bFLYCHEAT, bRESPAWNINVUL;
	public boolean bPICKUP, bSPECIAL, bSOLID, bSHOOTABLE, bNOSECTOR, bNOBLOCKMAP, bAMBUSH, bJUSTHIT, bJUSTATTACKED, bSPAWNCEILING, bNOGRAVITY, bDROPOFF, bNOCLIP, bFLOAT, bTELEPORT;
	public boolean bMISSILE, bDROPPED, bSHADOW, bNOBLOOD, bCORPSE, bINFLOAT, bCOUNTKILL, bCOUNTITEM, bSKULLFLY, bNOTDMATCH, bSPAWNSOUNDSOURCE, bFRIENDLY, bNOLIFTDROP, bSTEALTH;
	public boolean bICECORPSE, bDONTREFLECT, bWINDTHRUST, bDONTSEEKINVISIBLE, bBLASTED, bFLOORCLIP, bSPAWNFLOAT, bNOTELEPORT, bRIPPER, bPUSHABLE, bSLIDESONWALLS, bCANPASS;
	public boolean bCANNOTPUSH, bTHRUGHOST, bBOSS, bNODAMAGETHRUST, bDONTTRANSLATE, bTELESTOMP, bFLOATBOB, bTHRUACTORS, bACTIVATEIMPACT, bCANPUSHWALLS, bACTIVATEMCROSS, bACTIVATEPCROSS;
	public boolean bCANTLEAVEFLOORPIC, bNONSHOOTABLE, bINVULNERABLE, bDORMANT, bSEEKERMISSILE, bREFLECTIVE, bFLOORHUGGER, bCEILINGHUGGER, bNORADIUSDMG, bGHOST, bSPECIALFLOORCLIP;
	public boolean bALWAYSPUFF, bDONTSPLASH, bDONTOVERLAP, bDONTMORPH, bDONTSQUASH, bEXPLOCOUNT, bFULLVOLACTIVE, bISMONSTER, bSKYEXPLODE, bSTAYMORPHED, bDONTBLAST, bCANBLAST;
	public boolean bNOTARGET, bDONTGIB, bNOBLOCKMONST, bFULLVOLDEATH, bAVOIDMELEE, bSCREENSEEKER, bFOILINVUL, bNOTELEOTHER, bBLOODLESSIMPACT, bNOEXPLODEFLOOR, bPUFFONACTORS;
	public boolean bQUICKTORETALIATE, bNOICEDEATH, bRANDOMIZE, bFIXMAPTHINGPOS, bACTLIKEBRIDGE, bSTRIFEDAMAGE, bCANUSEWALLS, bFORCERADIUSDMG, bDONTFALL, bSEESDAGGERS, bINCOMBAT;
	public boolean bLOOKALLAROUND, bSTANDSTILL, bSPECTRAL, bNOSPLASHALERT, bSYNCHRONIZED, bNOTARGETSWITCH, bDONTHARMCLASS, bSHIELDREFLECT, bDEFLECT, bALLOWPARTICLES, bEXTREMEDEATH;
	public boolean bNOEXTREMEDEATH, bFRIGHTENED, bNOSKIN, bBOSSDEATH, bDONTDRAIN, bGETOWNER, bNODROPOFF, bNOFORWARDFALL, bCOUNTSECRET, bNODAMAGE, bBLOODSPLATTER, bOLDRADIUSDMG;
	public boolean bDEHEXPLOSION, bPIERCEARMOR, bNOBLOODDECALS, bUSESPECIAL, bNOPAIN, bALWAYSFAST, bNEVERFAST, bALWAYSRESPAWN, bNEVERRESPAWN, bDONTRIP, bNOINFIGHTING, bNOINTERACTION;
	public boolean bNOTIMEFREEZE, bPUFFGETSOWNER, bSPECIALFIREDAMAGE, bSUMMONEDMONSTER, bNOVERTICALMELEERANGE, bBRIGHT, bCANTSEEK, bPAINLESS, bMOVEWITHSECTOR, bNOBOSSRIP, bTHRUSPECIES;
	public boolean bMTHRUSPECIES, bFORCEPAIN, bNOFEAR, bBUMPSPECIAL, bDONTHARMSPECIES, bSTEPMISSILE, bNOTELEFRAG, bTOUCHY, bCANJUMP, bJUMPDOWN, bVULNERABLE, bNOTRIGGER, bADDITIVEPOISONDAMAGE;
	public boolean bADDITIVEPOISONDURATION, bBLOCKEDBYSOLIDACTORS, bNOMENU, bSEEINVISIBLE, bDONTCORPSE, bDOHARMSPECIES, bPOISONALWAYS, bNOTAUTOAIMED, bNOTONAUTOMAP, bRELATIVETOFLOOR;
	public boolean bNEVERTARGET, bNOTELESTOMP, bALWAYSTELEFRAG, bWEAPONSPAWN, bHARMFRIENDS, bBUDDHA, bFOILBUDDHA, bDONTTHRUST, bALLOWPAIN, bCAUSEPAIN, bTHRUREFLECT, bMIRRORREFLECT;
	public boolean bAIMREFLECT, bHITTARGET, bHITMASTER, bHITTRACER, bNODECAL, bFORCEDECAL, bLAXTELEFRAGDMG, bICESHATTER, bALLOWTHRUFLAGS, bUSEKILLSCRIPTS, bNOKILLSCRIPTS, bSPRITEANGLE;
	public boolean bSMASHABLE, bNOSHIELDREFLECT, bFORCEZERORADIUSDMG, bNOINFIGHTSPECIES, bFORCEINFIGHTING, bFRIGHTENING, bBLOCKASPLAYER, bDONTFACETALKER, bHITOWNER, bNOFRICTION;
	public boolean bNOFRICTIONBOUNCE, bRETARGETAFTERSLAM, bSTOPRAILS, bFALLDAMAGE, bMINVISIBLE, bMVISBLOCKED, bABSVIEWANGLES, bALLOWTHRUBITS, bFULLVOLSEE, bE1M8BOSS, bE2M8BOSS;
	public boolean bE3M8BOSS, bE4M8BOSS, bE4M6BOSS, bMAP07BOSS1, bMAP07BOSS2, bAVOIDHAZARDS, bSTAYONLIFT, bDONTFOLLOWPLAYERS, bSEEFRIENDLYMONSTERS, bCROSSLINECHECK, bMASTERNOSEE;
	public boolean bADDLIGHTLEVEL, bONLYSLAMSOLID, bSHADOWAIM, bDOSHADOWBLOCK, bSHADOWBLOCK, bSHADOWAIMVERT, bDECOUPLEDANIMATIONS, bNOSECTORDAMAGE, bISPUFF, bFORCESECTORDAMAGE;
	public boolean bNOAUTOOFFSKULLFLY, bVISIBILITYPULSE, bROCKETTRAIL, bGRENADETRAIL, bINVISIBLE, bFORCEYBILLBOARD, bFORCEXYBILLBOARD, bROLLSPRITE, bFLATSPRITE, bWALLSPRITE;
	public boolean bDONTFLIP, bROLLCENTER, bMASKROTATION, bABSMASKANGLE, bABSMASKPITCH, bXFLIP, bYFLIP, bINTERPOLATEANGLES, bDONTINTERPOLATE, bSPRITEFLIP, bZDOOMTRANS, bCASTSPRITESHADOW;
	public boolean bNOSPRITESHADOW, bINVISIBLEINMIRRORS, bONLYVISIBLEINMIRRORS, bBILLBOARDFACECAMERA, bBILLBOARDNOFACECAMERA, bFLIPSPRITEOFFSETX, bFLIPSPRITEOFFSETY, bCAMFOLLOWSPLAYER;
	public boolean bISOMETRICSPRITES, bSQUAREPIXELS, bSTRETCHPIXELS, bLIGHTMULTALPHA, bBOUNCEONWALLS, bBOUNCEONFLOORS, bBOUNCEONCEILINGS, bALLOWBOUNCEONACTORS, bBOUNCEAUTOOFF;
	public boolean bBOUNCELIKEHERETIC, bCANBOUNCEWATER, bNOWALLBOUNCESND, bNOBOUNCESOUND, bBOUNCEONACTORS, bEXPLODEONWATER, bMBFBOUNCER, bBOUNCEAUTOOFFFLOORONLY, bUSEBOUNCESTATE;
	public boolean bDONTBOUNCEONSHOOTABLES, bBOUNCEONUNRIPPABLES, bDONTBOUNCEONSKY, bKEEPBOUNCEANGLE, bBOUNCEMODIFIESPITCH, bNOSAVEGAME;
}
